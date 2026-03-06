package it.patric.levelexp.infrastructure.storage.sqlite;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import it.patric.levelexp.infrastructure.storage.StorageSettings;
import it.patric.levelexp.infrastructure.storage.jdbc.AbstractJdbcProfileRepository;
import it.patric.levelexp.infrastructure.storage.jdbc.RetryExecutor;
import it.patric.levelexp.infrastructure.storage.jdbc.StorageExceptionTranslator;
import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.bukkit.plugin.java.JavaPlugin;

public class SqliteProfileRepository extends AbstractJdbcProfileRepository {

    private final StorageSettings.SqliteSettings sqlite;

    public SqliteProfileRepository(JavaPlugin plugin,
                                   StorageSettings.SqliteSettings sqlite,
                                   RetryExecutor retryExecutor,
                                   StorageExceptionTranslator exceptionTranslator) {
        super(plugin, "sqlite", retryExecutor, exceptionTranslator);
        this.sqlite = sqlite;
    }

    @Override
    protected HikariDataSource buildDataSource() {
        File file = sqlite.file();
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }

        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:sqlite:" + file.getAbsolutePath());
        config.setPoolName("LevelEXP-SQLite");
        config.setMaximumPoolSize(1);
        config.setMinimumIdle(1);
        config.setConnectionTimeout(5000L);
        config.setInitializationFailTimeout(-1);
        return new HikariDataSource(config);
    }

    @Override
    protected String upsertSql() {
        return """
                INSERT INTO levelexp_profiles (player_uuid, points, bossbar_enabled, updated_at_epoch_ms)
                VALUES (?, ?, ?, ?)
                ON CONFLICT(player_uuid) DO UPDATE SET
                    points = excluded.points,
                    bossbar_enabled = excluded.bossbar_enabled,
                    updated_at_epoch_ms = excluded.updated_at_epoch_ms
                """;
    }

    @Override
    protected String progressionClaimSql() {
        return """
                INSERT OR IGNORE INTO levelexp_progression_claims (player_uuid, source_key, claim_key, claimed_at_epoch_ms)
                VALUES (?, ?, ?, ?)
                """;
    }

    @Override
    protected String ensureProfileForClaimSql() {
        return """
                INSERT INTO levelexp_profiles (player_uuid, points, bossbar_enabled, updated_at_epoch_ms)
                VALUES (?, 0, 1, ?)
                ON CONFLICT(player_uuid) DO NOTHING
                """;
    }

    @Override
    protected String seedProfileSql() {
        return """
                INSERT INTO levelexp_profiles (player_uuid, points, bossbar_enabled, updated_at_epoch_ms)
                VALUES (?, 0, 1, ?)
                ON CONFLICT(player_uuid) DO NOTHING
                """;
    }

    @Override
    protected String selectProfileForUpdateSql() {
        return """
                SELECT points, bossbar_enabled
                FROM levelexp_profiles
                WHERE player_uuid = ?
                """;
    }

    @Override
    protected String insertRewardIfAbsentSql() {
        return """
                INSERT OR IGNORE INTO levelexp_rewards_awarded (player_uuid, level, awarded_at_epoch_ms)
                VALUES (?, ?, ?)
                """;
    }

    @Override
    protected String insertClusterChangeSql() {
        return """
                INSERT INTO levelexp_cluster_changes (
                    player_uuid,
                    source_node_id,
                    points,
                    level,
                    bossbar_enabled,
                    reason,
                    changed_at_epoch_ms
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
    }

    @Override
    protected String repairClusterChangesTableSql() {
        return """
                CREATE TABLE IF NOT EXISTS levelexp_cluster_changes (
                    change_id INTEGER PRIMARY KEY AUTOINCREMENT,
                    player_uuid TEXT NOT NULL,
                    source_node_id TEXT NOT NULL,
                    points INTEGER NOT NULL,
                    level INTEGER NOT NULL,
                    bossbar_enabled INTEGER NOT NULL,
                    reason TEXT NOT NULL,
                    changed_at_epoch_ms INTEGER NOT NULL
                )
                """;
    }

    @Override
    protected String migrationBackendId() {
        return "sqlite";
    }

    @Override
    protected void postInit(DataSource dataSource) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA busy_timeout = " + sqlite.busyTimeoutMs());
                statement.execute("PRAGMA journal_mode = " + sqlite.journalMode());
                statement.execute("PRAGMA synchronous = " + sqlite.synchronous());
            }
        }
    }
}
