package it.patric.levelexp.infrastructure.storage.jdbc;

import com.zaxxer.hikari.HikariDataSource;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.api.model.LevelProgressSnapshot;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import it.patric.levelexp.core.domain.LevelStateResolver;
import it.patric.levelexp.core.port.ClusterChangeEntry;
import it.patric.levelexp.core.port.ProfileMutationRepository;
import it.patric.levelexp.core.port.ProfileRepository;
import it.patric.levelexp.infrastructure.storage.StorageUnavailableException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import javax.sql.DataSource;
import org.bukkit.plugin.java.JavaPlugin;

public abstract class AbstractJdbcProfileRepository implements ProfileMutationRepository {

    protected final JavaPlugin plugin;
    protected final RetryExecutor retryExecutor;
    protected final StorageExceptionTranslator exceptionTranslator;
    private final String backendId;
    private final ReentrantLock schemaRepairLock = new ReentrantLock();
    private static final long SCHEMA_REPAIR_COOLDOWN_MS = 30_000L;

    private volatile HikariDataSource dataSource;
    private volatile long lastSchemaRepairAttemptAt = 0L;

    protected AbstractJdbcProfileRepository(JavaPlugin plugin,
                                            String backendId,
                                            RetryExecutor retryExecutor,
                                            StorageExceptionTranslator exceptionTranslator) {
        this.plugin = plugin;
        this.backendId = backendId;
        this.retryExecutor = retryExecutor;
        this.exceptionTranslator = exceptionTranslator;
    }

    @Override
    public synchronized void init() {
        if (dataSource != null) {
            return;
        }
        try {
            HikariDataSource built = buildDataSource();
            ensureSchemaAndMigrate(built);
            postInit(built);
            dataSource = built;
        } catch (Exception ex) {
            throw exceptionTranslator.translate(backendId, "init", ex);
        }
    }

    @Override
    public boolean ping() {
        return withRetry("ping", () -> {
            try (Connection connection = connection()) {
                try (PreparedStatement statement = connection.prepareStatement("SELECT 1")) {
                    statement.executeQuery();
                    return true;
                }
            }
        });
    }

    @Override
    public Optional<LevelProfile> load(UUID playerId) {
        return withRetry("load", () -> {
            try (Connection connection = connection()) {
                return loadInternal(connection, playerId);
            }
        });
    }

    @Override
    public List<LevelProfile> loadAll() {
        return withRetry("loadAll", () -> {
            try (Connection connection = connection()) {
                Map<UUID, Set<Integer>> awardedByPlayer = loadAllAwarded(connection);
                List<LevelProfile> out = new ArrayList<>();
                try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT player_uuid, points, bossbar_enabled FROM levelexp_profiles"
                )) {
                    try (ResultSet resultSet = statement.executeQuery()) {
                        while (resultSet.next()) {
                            UUID playerId = UUID.fromString(resultSet.getString("player_uuid"));
                            out.add(new LevelProfile(
                                    playerId,
                                    resultSet.getLong("points"),
                                    1,
                                    0L,
                                    0L,
                                    resultSet.getBoolean("bossbar_enabled"),
                                    awardedByPlayer.getOrDefault(playerId, Set.of())
                            ));
                        }
                    }
                }
                return List.copyOf(out);
            }
        });
    }

    @Override
    public void save(LevelProfile profile) {
        withRetry("save", () -> {
            try (Connection connection = connection()) {
                connection.setAutoCommit(false);
                try {
                    upsertProfile(connection, profile.playerId(), profile.points(), profile.bossBarEnabled());
                    syncAwardedLevels(connection, profile.playerId(), profile.awardedLevels());
                    connection.commit();
                } catch (SQLException ex) {
                    connection.rollback();
                    throw ex;
                } finally {
                    connection.setAutoCommit(true);
                }
                return null;
            }
        });
    }

    @Override
    public boolean setBossBarEnabled(UUID playerId, boolean enabled) {
        return withRetry("setBossBarEnabled", () -> {
            try (Connection connection = connection()) {
                connection.setAutoCommit(false);
                try {
                    long points = fetchPoints(connection, playerId).orElse(0L);
                    upsertProfile(connection, playerId, points, enabled);
                    connection.commit();
                } catch (SQLException ex) {
                    connection.rollback();
                    throw ex;
                } finally {
                    connection.setAutoCommit(true);
                }
                return true;
            }
        });
    }

    @Override
    public MutationResult mutatePlayer(
            UUID playerId,
            MutationCommand command,
            LevelCurveCalculator levelCurveCalculator,
            LevelStateResolver levelStateResolver
    ) {
        if (playerId == null || command == null || levelCurveCalculator == null || levelStateResolver == null) {
            throw new IllegalArgumentException("mutatePlayer requires non-null arguments");
        }
        if ((command.operationType() == OperationType.ADD_POINTS || command.operationType() == OperationType.REMOVE_POINTS)
                && command.amount() <= 0L) {
            return withRetry("mutatePlayer-noop", () -> {
                try (Connection connection = connection()) {
                    LevelProfile current = loadInternal(connection, playerId).orElseGet(() -> LevelProfile.empty(playerId));
                    LevelStateResolver.ResolvedState resolved = levelStateResolver.resolve(current.points());
                    LevelProfile normalized = new LevelProfile(
                            playerId,
                            current.points(),
                            resolved.level(),
                            resolved.pointsIntoLevel(),
                            resolved.pointsToNextLevel(),
                            current.bossBarEnabled(),
                            current.awardedLevels()
                    );
                    LevelProgressSnapshot snapshot = new LevelProgressSnapshot(
                            playerId,
                            normalized.points(),
                            normalized.points(),
                            normalized.level(),
                            normalized.level(),
                            normalized.pointsIntoLevel(),
                            normalized.pointsToNextLevel(),
                            normalized.pointsToNextLevel() <= 0L ? 1.0D : (normalized.pointsIntoLevel() / (double) normalized.pointsToNextLevel()),
                            normalizeReason(command.reason())
                    );
                    return new MutationResult(
                            normalized,
                            normalized,
                            snapshot,
                            List.of(),
                            normalized.awardedLevels(),
                            false,
                            false,
                            true,
                            0L
                    );
                }
            });
        }
        return withRetry("mutatePlayer", () -> {
            try (Connection connection = connection()) {
                connection.setAutoCommit(false);
                try {
                    long now = System.currentTimeMillis();
                    seedProfile(connection, playerId, now);
                    LockedProfileRow locked = loadLockedProfileRow(connection, playerId);
                    Set<Integer> awardedBefore = loadAwardedLevels(connection, playerId);

                    long oldPoints = locked.points();
                    boolean oldBossBarEnabled = locked.bossBarEnabled();
                    LevelStateResolver.ResolvedState oldState = levelStateResolver.resolve(oldPoints);
                    long newPoints = oldPoints;
                    boolean newBossBarEnabled = oldBossBarEnabled;
                    boolean noOp = false;

                    switch (command.operationType()) {
                        case ADD_POINTS -> {
                            if (command.amount() <= 0L) {
                                noOp = true;
                            } else {
                                newPoints = safeAdd(oldPoints, command.amount());
                            }
                        }
                        case REMOVE_POINTS -> {
                            if (command.amount() <= 0L) {
                                noOp = true;
                            } else {
                                newPoints = Math.max(0L, oldPoints - command.amount());
                            }
                        }
                        case SET_POINTS -> newPoints = Math.max(0L, command.absolutePoints());
                        case SET_LEVEL -> {
                            int safeLevel = Math.max(1, command.targetLevel());
                            newPoints = levelCurveCalculator.pointsRequiredForLevel(safeLevel);
                        }
                        case RECOMPUTE -> newPoints = oldPoints;
                        case SET_BOSSBAR -> newBossBarEnabled = command.bossBarEnabled();
                    }

                    LevelStateResolver.ResolvedState newState = levelStateResolver.resolve(newPoints);
                    boolean pointsChanged = newPoints != oldPoints;
                    boolean bossBarChanged = newBossBarEnabled != oldBossBarEnabled;
                    boolean levelChanged = oldState.level() != newState.level();

                    List<Integer> traversedLevels = levelsCrossedUp(oldState.level(), newState.level());
                    List<Integer> levelsToReward;
                    Set<Integer> awardedAfter = awardedBefore;

                    if (!traversedLevels.isEmpty() && command.rewardsOneTime()) {
                        levelsToReward = insertAndCollectNewRewards(connection, playerId, traversedLevels, now);
                        if (!levelsToReward.isEmpty()) {
                            Set<Integer> merged = new HashSet<>(awardedBefore);
                            merged.addAll(levelsToReward);
                            awardedAfter = Set.copyOf(merged);
                        }
                    } else if (!traversedLevels.isEmpty()) {
                        levelsToReward = List.copyOf(traversedLevels);
                    } else {
                        levelsToReward = List.of();
                    }

                    if (pointsChanged || bossBarChanged) {
                        upsertProfile(connection, playerId, newPoints, newBossBarEnabled);
                    }
                    upsertAdvancementSyncLevel(connection, playerId, newState.level(), now);

                    long clusterChangeId = 0L;
                    if ((pointsChanged || bossBarChanged || levelChanged) && !noOp) {
                        clusterChangeId = appendClusterChangeTx(
                                connection,
                                playerId,
                                resolveNodeId(),
                                newPoints,
                                newState.level(),
                                newBossBarEnabled,
                                normalizeReason(command.reason()),
                                now
                        );
                    }

                    connection.commit();

                    LevelProfile beforeProfile = new LevelProfile(
                            playerId,
                            oldPoints,
                            oldState.level(),
                            oldState.pointsIntoLevel(),
                            oldState.pointsToNextLevel(),
                            oldBossBarEnabled,
                            awardedBefore
                    );
                    LevelProfile afterProfile = new LevelProfile(
                            playerId,
                            newPoints,
                            newState.level(),
                            newState.pointsIntoLevel(),
                            newState.pointsToNextLevel(),
                            newBossBarEnabled,
                            awardedAfter
                    );

                    LevelProgressSnapshot snapshot = new LevelProgressSnapshot(
                            playerId,
                            oldPoints,
                            newPoints,
                            oldState.level(),
                            newState.level(),
                            newState.pointsIntoLevel(),
                            newState.pointsToNextLevel(),
                            newState.progressPct(),
                            normalizeReason(command.reason())
                    );

                    return new MutationResult(
                            beforeProfile,
                            afterProfile,
                            snapshot,
                            levelsToReward,
                            awardedAfter,
                            pointsChanged,
                            bossBarChanged,
                            noOp,
                            clusterChangeId
                    );
                } catch (SQLException ex) {
                    connection.rollback();
                    throw ex;
                } finally {
                    connection.setAutoCommit(true);
                }
            }
        });
    }

    @Override
    public boolean tryClaimProgressionKey(UUID playerId, String sourceKey, String claimKey) {
        if (playerId == null || sourceKey == null || sourceKey.isBlank() || claimKey == null || claimKey.isBlank()) {
            return false;
        }
        String normalizedSource = sourceKey.trim().toLowerCase(Locale.ROOT);
        String normalizedClaim = claimKey.trim().toLowerCase(Locale.ROOT);
        long now = System.currentTimeMillis();
        return withRetry("tryClaimProgressionKey", () -> {
            try (Connection connection = connection();
                 PreparedStatement ensureProfileStatement = connection.prepareStatement(ensureProfileForClaimSql());
                 PreparedStatement claimStatement = connection.prepareStatement(progressionClaimSql())) {
                ensureProfileStatement.setString(1, playerId.toString());
                ensureProfileStatement.setLong(2, now);
                ensureProfileStatement.executeUpdate();

                claimStatement.setString(1, playerId.toString());
                claimStatement.setString(2, normalizedSource);
                claimStatement.setString(3, normalizedClaim);
                claimStatement.setLong(4, now);
                int updated = claimStatement.executeUpdate();
                return updated > 0;
            }
        });
    }

    @Override
    public long appendClusterChange(
            UUID playerId,
            String sourceNodeId,
            long points,
            int level,
            boolean bossBarEnabled,
            String reason,
            long changedAtEpochMs
    ) {
        if (playerId == null) {
            return 0L;
        }
        return withRetry("appendClusterChange", () -> {
            try (Connection connection = connection()) {
                return appendClusterChangeTx(
                        connection,
                        playerId,
                        sourceNodeId,
                        points,
                        level,
                        bossBarEnabled,
                        normalizeReason(reason),
                        changedAtEpochMs <= 0L ? System.currentTimeMillis() : changedAtEpochMs
                );
            }
        });
    }

    @Override
    public List<ClusterChangeEntry> fetchClusterChangesAfter(long changeId, String currentNodeId, int limit) {
        int safeLimit = Math.max(1, limit);
        return withRetry("fetchClusterChangesAfter", () -> {
            try (Connection connection = connection();
                 PreparedStatement statement = connection.prepareStatement("""
                         SELECT change_id, player_uuid, source_node_id, points, level, bossbar_enabled, reason, changed_at_epoch_ms
                         FROM levelexp_cluster_changes
                         WHERE change_id > ? AND source_node_id <> ?
                         ORDER BY change_id ASC
                         LIMIT ?
                         """)) {
                statement.setLong(1, Math.max(0L, changeId));
                statement.setString(2, currentNodeId == null ? "" : currentNodeId);
                statement.setInt(3, safeLimit);
                try (ResultSet resultSet = statement.executeQuery()) {
                    List<ClusterChangeEntry> out = new ArrayList<>();
                    while (resultSet.next()) {
                        out.add(new ClusterChangeEntry(
                                resultSet.getLong("change_id"),
                                UUID.fromString(resultSet.getString("player_uuid")),
                                resultSet.getString("source_node_id"),
                                resultSet.getLong("points"),
                                resultSet.getInt("level"),
                                resultSet.getBoolean("bossbar_enabled"),
                                resultSet.getString("reason"),
                                resultSet.getLong("changed_at_epoch_ms")
                        ));
                    }
                    return List.copyOf(out);
                }
            }
        });
    }

    @Override
    public long findClusterReplayCursor(long replayWindowSeconds) {
        long now = System.currentTimeMillis();
        long cutoff = now - Math.max(1L, replayWindowSeconds) * 1000L;
        return withRetry("findClusterReplayCursor", () -> {
            try (Connection connection = connection()) {
                long min = queryLong(connection, "SELECT MIN(change_id) AS v FROM levelexp_cluster_changes WHERE changed_at_epoch_ms >= ?", cutoff);
                if (min > 0L) {
                    return min - 1L;
                }
                long max = queryLong(connection, "SELECT MAX(change_id) AS v FROM levelexp_cluster_changes", null);
                return Math.max(0L, max);
            }
        });
    }

    @Override
    public long latestClusterChangeId() {
        return withRetry("latestClusterChangeId", () -> {
            try (Connection connection = connection()) {
                return Math.max(0L, queryLong(connection, "SELECT MAX(change_id) AS v FROM levelexp_cluster_changes", null));
            }
        });
    }

    @Override
    public long estimateClusterLagMs(long lastSeenChangeId, String currentNodeId) {
        long now = System.currentTimeMillis();
        return withRetry("estimateClusterLagMs", () -> {
            try (Connection connection = connection();
                 PreparedStatement statement = connection.prepareStatement("""
                         SELECT MIN(changed_at_epoch_ms) AS v
                         FROM levelexp_cluster_changes
                         WHERE change_id > ? AND source_node_id <> ?
                         """)) {
                statement.setLong(1, Math.max(0L, lastSeenChangeId));
                statement.setString(2, currentNodeId == null ? "" : currentNodeId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        return 0L;
                    }
                    long ts = resultSet.getLong("v");
                    if (ts <= 0L) {
                        return 0L;
                    }
                    return Math.max(0L, now - ts);
                }
            }
        });
    }

    @Override
    public String backendId() {
        return backendId;
    }

    @Override
    public int loadAdvancementSyncLevel(UUID playerId) {
        if (playerId == null) {
            return 0;
        }
        return withRetry("loadAdvancementSyncLevel", () -> {
            try (Connection connection = connection();
                 PreparedStatement statement = connection.prepareStatement(
                         "SELECT last_adv_sync_level FROM levelexp_player_meta WHERE player_uuid = ?"
                 )) {
                statement.setString(1, playerId.toString());
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        return 0;
                    }
                    return Math.max(0, resultSet.getInt("last_adv_sync_level"));
                }
            }
        });
    }

    @Override
    public void saveAdvancementSyncLevel(UUID playerId, int level) {
        if (playerId == null) {
            return;
        }
        int safeLevel = Math.max(0, level);
        withRetry("saveAdvancementSyncLevel", () -> {
            try (Connection connection = connection()) {
                connection.setAutoCommit(false);
                try {
                    long points = fetchPoints(connection, playerId).orElse(0L);
                    boolean bossbarEnabled = fetchBossBarEnabled(connection, playerId).orElse(true);
                    upsertProfile(connection, playerId, points, bossbarEnabled);

                    Integer current = null;
                    try (PreparedStatement currentStatement = connection.prepareStatement(
                            "SELECT last_adv_sync_level FROM levelexp_player_meta WHERE player_uuid = ?"
                    )) {
                        currentStatement.setString(1, playerId.toString());
                        try (ResultSet currentResult = currentStatement.executeQuery()) {
                            if (currentResult.next()) {
                                current = Math.max(0, currentResult.getInt("last_adv_sync_level"));
                            }
                        }
                    }

                    int nextLevel = current == null ? safeLevel : Math.max(current, safeLevel);
                    if (current == null) {
                        try (PreparedStatement insertStatement = connection.prepareStatement(
                                "INSERT INTO levelexp_player_meta (player_uuid, last_adv_sync_level, updated_at_epoch_ms) VALUES (?, ?, ?)"
                        )) {
                            insertStatement.setString(1, playerId.toString());
                            insertStatement.setInt(2, nextLevel);
                            insertStatement.setLong(3, System.currentTimeMillis());
                            insertStatement.executeUpdate();
                        }
                    } else if (nextLevel != current) {
                        try (PreparedStatement updateStatement = connection.prepareStatement(
                                "UPDATE levelexp_player_meta SET last_adv_sync_level = ?, updated_at_epoch_ms = ? WHERE player_uuid = ?"
                        )) {
                            updateStatement.setInt(1, nextLevel);
                            updateStatement.setLong(2, System.currentTimeMillis());
                            updateStatement.setString(3, playerId.toString());
                            updateStatement.executeUpdate();
                        }
                    }
                    connection.commit();
                } catch (SQLException ex) {
                    connection.rollback();
                    throw ex;
                } finally {
                    connection.setAutoCommit(true);
                }
                return null;
            }
        });
    }

    @Override
    public synchronized void close() {
        HikariDataSource current = dataSource;
        dataSource = null;
        if (current != null) {
            current.close();
        }
    }

    protected abstract HikariDataSource buildDataSource();

    protected abstract String upsertSql();

    protected abstract String progressionClaimSql();

    protected abstract String ensureProfileForClaimSql();

    protected abstract String seedProfileSql();

    protected abstract String selectProfileForUpdateSql();

    protected abstract String insertRewardIfAbsentSql();

    protected abstract String insertClusterChangeSql();

    protected abstract String repairClusterChangesTableSql();

    protected abstract String migrationBackendId();

    protected void postInit(DataSource ignored) throws SQLException {
        // default no-op
    }

    private void runMigrations(DataSource dataSource) throws SQLException {
        MigrationRunner migrationRunner = new MigrationRunner(
                plugin,
                migrationBackendId(),
                dataSource,
                new SchemaVersionDao()
        );
        migrationRunner.migrate();
    }

    private void ensureSchemaAndMigrate(DataSource currentDataSource) throws SQLException {
        runMigrations(currentDataSource);
        repairCriticalTables(currentDataSource);
        sanityCheckSchema(currentDataSource);
    }

    private void repairCriticalTables(DataSource currentDataSource) throws SQLException {
        try (Connection connection = currentDataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS levelexp_profiles (
                        player_uuid VARCHAR(36) PRIMARY KEY,
                        points BIGINT NOT NULL,
                        bossbar_enabled BOOLEAN NOT NULL,
                        updated_at_epoch_ms BIGINT NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS levelexp_rewards_awarded (
                        player_uuid VARCHAR(36) NOT NULL,
                        level INT NOT NULL,
                        awarded_at_epoch_ms BIGINT NOT NULL,
                        PRIMARY KEY (player_uuid, level)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS levelexp_progression_claims (
                        player_uuid VARCHAR(36) NOT NULL,
                        source_key VARCHAR(120) NOT NULL,
                        claim_key VARCHAR(255) NOT NULL,
                        claimed_at_epoch_ms BIGINT NOT NULL,
                        PRIMARY KEY (player_uuid, source_key, claim_key)
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS levelexp_player_meta (
                        player_uuid VARCHAR(36) PRIMARY KEY,
                        last_adv_sync_level INT NOT NULL DEFAULT 0,
                        updated_at_epoch_ms BIGINT NOT NULL
                    )
                    """);
            statement.execute(repairClusterChangesTableSql());
        }
    }

    private void sanityCheckSchema(DataSource currentDataSource) throws SQLException {
        try (Connection connection = currentDataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("SELECT 1 FROM levelexp_profiles WHERE 1=0");
            statement.execute("SELECT 1 FROM levelexp_rewards_awarded WHERE 1=0");
            statement.execute("SELECT 1 FROM levelexp_progression_claims WHERE 1=0");
            statement.execute("SELECT 1 FROM levelexp_player_meta WHERE 1=0");
            statement.execute("SELECT 1 FROM levelexp_cluster_changes WHERE 1=0");
        }
    }

    private Connection connection() throws SQLException {
        if (dataSource == null) {
            throw new SQLException("Repository " + backendId + " not initialized");
        }
        return dataSource.getConnection();
    }

    private Optional<LevelProfile> loadInternal(Connection connection, UUID playerId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT points, bossbar_enabled FROM levelexp_profiles WHERE player_uuid = ?"
        )) {
            statement.setString(1, playerId.toString());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }
                long points = resultSet.getLong("points");
                boolean bossBarEnabled = resultSet.getBoolean("bossbar_enabled");
                Set<Integer> awardedLevels = loadAwardedLevels(connection, playerId);
                return Optional.of(new LevelProfile(playerId, points, 1, 0L, 0L, bossBarEnabled, awardedLevels));
            }
        }
    }

    private Optional<Long> fetchPoints(Connection connection, UUID playerId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT points FROM levelexp_profiles WHERE player_uuid = ?"
        )) {
            statement.setString(1, playerId.toString());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(resultSet.getLong("points"));
                }
                return Optional.empty();
            }
        }
    }

    private Optional<Boolean> fetchBossBarEnabled(Connection connection, UUID playerId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT bossbar_enabled FROM levelexp_profiles WHERE player_uuid = ?"
        )) {
            statement.setString(1, playerId.toString());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return Optional.of(resultSet.getBoolean("bossbar_enabled"));
                }
                return Optional.empty();
            }
        }
    }

    private void upsertProfile(Connection connection, UUID playerId, long points, boolean bossBarEnabled) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(upsertSql())) {
            statement.setString(1, playerId.toString());
            statement.setLong(2, points);
            statement.setBoolean(3, bossBarEnabled);
            statement.setLong(4, System.currentTimeMillis());
            statement.executeUpdate();
        }
    }

    private void seedProfile(Connection connection, UUID playerId, long now) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(seedProfileSql())) {
            statement.setString(1, playerId.toString());
            statement.setLong(2, now);
            statement.executeUpdate();
        }
    }

    private LockedProfileRow loadLockedProfileRow(Connection connection, UUID playerId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(selectProfileForUpdateSql())) {
            statement.setString(1, playerId.toString());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return new LockedProfileRow(
                            resultSet.getLong("points"),
                            resultSet.getBoolean("bossbar_enabled")
                    );
                }
            }
        }
        return new LockedProfileRow(0L, true);
    }

    private List<Integer> levelsCrossedUp(int oldLevel, int newLevel) {
        if (newLevel <= oldLevel) {
            return List.of();
        }
        List<Integer> out = new ArrayList<>();
        for (int level = oldLevel + 1; level <= newLevel; level++) {
            out.add(level);
        }
        return List.copyOf(out);
    }

    private List<Integer> insertAndCollectNewRewards(
            Connection connection,
            UUID playerId,
            List<Integer> traversedLevels,
            long now
    ) throws SQLException {
        if (traversedLevels.isEmpty()) {
            return List.of();
        }
        List<Integer> inserted = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(insertRewardIfAbsentSql())) {
            for (Integer level : traversedLevels) {
                statement.setString(1, playerId.toString());
                statement.setInt(2, level);
                statement.setLong(3, now);
                int updated = statement.executeUpdate();
                if (updated > 0) {
                    inserted.add(level);
                }
            }
        }
        return List.copyOf(inserted);
    }

    private void upsertAdvancementSyncLevel(Connection connection, UUID playerId, int level, long now) throws SQLException {
        Integer current = null;
        try (PreparedStatement currentStatement = connection.prepareStatement(
                "SELECT last_adv_sync_level FROM levelexp_player_meta WHERE player_uuid = ?"
        )) {
            currentStatement.setString(1, playerId.toString());
            try (ResultSet currentResult = currentStatement.executeQuery()) {
                if (currentResult.next()) {
                    current = Math.max(0, currentResult.getInt("last_adv_sync_level"));
                }
            }
        }

        int safeLevel = Math.max(0, level);
        int nextLevel = current == null ? safeLevel : Math.max(current, safeLevel);
        if (current == null) {
            try (PreparedStatement insertStatement = connection.prepareStatement(
                    "INSERT INTO levelexp_player_meta (player_uuid, last_adv_sync_level, updated_at_epoch_ms) VALUES (?, ?, ?)"
            )) {
                insertStatement.setString(1, playerId.toString());
                insertStatement.setInt(2, nextLevel);
                insertStatement.setLong(3, now);
                insertStatement.executeUpdate();
            }
        } else if (nextLevel != current) {
            try (PreparedStatement updateStatement = connection.prepareStatement(
                    "UPDATE levelexp_player_meta SET last_adv_sync_level = ?, updated_at_epoch_ms = ? WHERE player_uuid = ?"
            )) {
                updateStatement.setInt(1, nextLevel);
                updateStatement.setLong(2, now);
                updateStatement.setString(3, playerId.toString());
                updateStatement.executeUpdate();
            }
        }
    }

    private long appendClusterChangeTx(
            Connection connection,
            UUID playerId,
            String sourceNodeId,
            long points,
            int level,
            boolean bossBarEnabled,
            String reason,
            long changedAtEpochMs
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(insertClusterChangeSql(), Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, playerId.toString());
            statement.setString(2, sourceNodeId == null ? "" : sourceNodeId);
            statement.setLong(3, points);
            statement.setInt(4, level);
            statement.setBoolean(5, bossBarEnabled);
            statement.setString(6, normalizeReason(reason));
            statement.setLong(7, changedAtEpochMs);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
        }
        try (PreparedStatement statement = connection.prepareStatement("SELECT MAX(change_id) AS v FROM levelexp_cluster_changes");
             ResultSet resultSet = statement.executeQuery()) {
            if (resultSet.next()) {
                return Math.max(0L, resultSet.getLong("v"));
            }
        }
        return 0L;
    }

    private Set<Integer> loadAwardedLevels(Connection connection, UUID playerId) throws SQLException {
        Set<Integer> out = new HashSet<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT level FROM levelexp_rewards_awarded WHERE player_uuid = ?"
        )) {
            statement.setString(1, playerId.toString());
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    out.add(resultSet.getInt("level"));
                }
            }
        }
        return Set.copyOf(out);
    }

    private Map<UUID, Set<Integer>> loadAllAwarded(Connection connection) throws SQLException {
        Map<UUID, Set<Integer>> out = new HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT player_uuid, level FROM levelexp_rewards_awarded"
        )) {
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    UUID playerId = UUID.fromString(resultSet.getString("player_uuid"));
                    int level = resultSet.getInt("level");
                    out.computeIfAbsent(playerId, ignored -> new HashSet<>()).add(level);
                }
            }
        }
        return out;
    }

    private void syncAwardedLevels(Connection connection, UUID playerId, Set<Integer> targetLevels) throws SQLException {
        Set<Integer> existing = loadAwardedLevels(connection, playerId);
        Set<Integer> target = new HashSet<>(targetLevels == null ? Set.of() : targetLevels);

        Set<Integer> toInsert = new HashSet<>(target);
        toInsert.removeAll(existing);

        Set<Integer> toDelete = new HashSet<>(existing);
        toDelete.removeAll(target);

        if (!toInsert.isEmpty()) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO levelexp_rewards_awarded (player_uuid, level, awarded_at_epoch_ms) VALUES (?, ?, ?)"
            )) {
                for (Integer level : toInsert) {
                    statement.setString(1, playerId.toString());
                    statement.setInt(2, level);
                    statement.setLong(3, System.currentTimeMillis());
                    statement.addBatch();
                }
                statement.executeBatch();
            }
        }

        if (!toDelete.isEmpty()) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM levelexp_rewards_awarded WHERE player_uuid = ? AND level = ?"
            )) {
                for (Integer level : toDelete) {
                    statement.setString(1, playerId.toString());
                    statement.setInt(2, level);
                    statement.addBatch();
                }
                statement.executeBatch();
            }
        }
    }

    private long queryLong(Connection connection, String sql, Long optionalParam) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            if (optionalParam != null) {
                statement.setLong(1, optionalParam);
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return 0L;
                }
                return resultSet.getLong("v");
            }
        }
    }

    private String normalizeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return "unspecified";
        }
        return reason;
    }

    private long safeAdd(long left, long right) {
        if (Long.MAX_VALUE - left < right) {
            return Long.MAX_VALUE;
        }
        return left + right;
    }

    private String resolveNodeId() {
        String configured = plugin.getConfig().getString("cluster.node_id", "auto");
        if (configured != null && !configured.isBlank() && !"auto".equalsIgnoreCase(configured.trim())) {
            return configured.trim();
        }
        String env = System.getenv("LEVEL_EXP_NODE_ID");
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        String host = System.getenv("HOSTNAME");
        if (host != null && !host.isBlank()) {
            return host.trim();
        }
        return plugin.getServer().getName().replace(' ', '_').toLowerCase(Locale.ROOT);
    }

    private <T> T withRetry(String operation, RetryExecutor.CheckedSupplier<T> supplier) {
        return retryExecutor.execute(
                () -> executeWithRepair(operation, supplier),
                exceptionTranslator::isTransient
        );
    }

    private <T> T executeWithRepair(String operation, RetryExecutor.CheckedSupplier<T> supplier) {
        try {
            return supplier.get();
        } catch (StorageUnavailableException ex) {
            return tryRepairAndRetry(operation, supplier, ex);
        } catch (Exception ex) {
            StorageUnavailableException translated = exceptionTranslator.translate(backendId, operation, ex);
            return tryRepairAndRetry(operation, supplier, translated);
        }
    }

    private <T> T tryRepairAndRetry(
            String operation,
            RetryExecutor.CheckedSupplier<T> supplier,
            StorageUnavailableException translated
    ) {
        if (!exceptionTranslator.isSchemaRelated(translated)) {
            throw translated;
        }

        if (!attemptSchemaRepair(operation, translated)) {
            throw translated;
        }

        try {
            return supplier.get();
        } catch (StorageUnavailableException ex) {
            throw ex;
        } catch (Exception ex) {
            throw exceptionTranslator.translate(backendId, operation + ":post-repair", ex);
        }
    }

    private boolean attemptSchemaRepair(String operation, Throwable cause) {
        long now = System.currentTimeMillis();
        if (now - lastSchemaRepairAttemptAt < SCHEMA_REPAIR_COOLDOWN_MS) {
            return false;
        }

        schemaRepairLock.lock();
        try {
            long lockNow = System.currentTimeMillis();
            if (lockNow - lastSchemaRepairAttemptAt < SCHEMA_REPAIR_COOLDOWN_MS) {
                return false;
            }
            lastSchemaRepairAttemptAt = lockNow;

            HikariDataSource current = dataSource;
            if (current == null) {
                return false;
            }
            plugin.getLogger().warning(
                    "Storage schema issue detected on backend=" + backendId + " op=" + operation
                            + ". Starting auto-repair."
            );
            ensureSchemaAndMigrate(current);
            plugin.getLogger().info("Storage auto-repair completed for backend=" + backendId + ".");
            return true;
        } catch (Exception repairError) {
            plugin.getLogger().warning(
                    "Storage auto-repair failed backend=" + backendId + ": " + repairError.getMessage()
                            + " (cause: " + (cause == null ? "n/a" : cause.getMessage()) + ")"
            );
            return false;
        } finally {
            schemaRepairLock.unlock();
        }
    }

    private record LockedProfileRow(long points, boolean bossBarEnabled) {
    }
}
