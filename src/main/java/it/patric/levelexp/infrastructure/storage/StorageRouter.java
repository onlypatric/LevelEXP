package it.patric.levelexp.infrastructure.storage;

import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import it.patric.levelexp.core.domain.LevelStateResolver;
import it.patric.levelexp.core.port.ClusterChangeEntry;
import it.patric.levelexp.core.port.ProfileMutationRepository;
import it.patric.levelexp.core.port.ProfileRepository;
import it.patric.levelexp.infrastructure.storage.jdbc.RetryExecutor;
import it.patric.levelexp.infrastructure.storage.jdbc.StorageExceptionTranslator;
import it.patric.levelexp.infrastructure.storage.mysql.MySqlProfileRepository;
import it.patric.levelexp.infrastructure.storage.sqlite.SqliteProfileRepository;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.plugin.java.JavaPlugin;

public class StorageRouter implements ProfileMutationRepository {

    private final JavaPlugin plugin;
    private final StorageSettings settings;
    private final Map<StorageBackend, ProfileRepository> repositories;
    private final ReentrantLock switchLock = new ReentrantLock();
    private volatile StorageBackend activeBackend;
    private volatile BukkitTask healthCheckTask;
    private volatile long lastHealthWarnAt = 0L;

    public StorageRouter(JavaPlugin plugin, FileConfiguration config) {
        this.plugin = plugin;
        this.settings = StorageSettings.from(plugin, config);

        StorageExceptionTranslator translator = new StorageExceptionTranslator();
        RetryExecutor retryExecutor = new RetryExecutor(settings.retry());

        Map<StorageBackend, ProfileRepository> storageMap = new EnumMap<>(StorageBackend.class);
        storageMap.put(StorageBackend.MYSQL, new MySqlProfileRepository(plugin, settings.mysql(), retryExecutor, translator));
        storageMap.put(StorageBackend.SQLITE, new SqliteProfileRepository(plugin, settings.sqlite(), retryExecutor, translator));
        this.repositories = Map.copyOf(storageMap);

        this.activeBackend = initializeStartupBackend();
    }

    public String selectedStorage() {
        return activeBackend.id();
    }

    public SwitchResult switchTo(StorageBackend target) {
        switchLock.lock();
        try {
            if (target == null) {
                return SwitchResult.failure("invalid-target");
            }
            if (target == activeBackend) {
                return SwitchResult.alreadyActive(target.id());
            }

            ProfileRepository current = repositories.get(activeBackend);
            ProfileRepository targetRepo = repositories.get(target);
            if (targetRepo == null || current == null) {
                return SwitchResult.failure("repository-not-found");
            }

            try {
                targetRepo.init();
                if (!targetRepo.ping()) {
                    return SwitchResult.failure("target-unreachable");
                }

                List<LevelProfile> snapshot = current.loadAll();
                for (LevelProfile profile : snapshot) {
                    targetRepo.save(profile);
                }

                activeBackend = target;
                plugin.getLogger().info("Storage switched from " + current.backendId() + " to " + target.id());
                return SwitchResult.success(target.id(), snapshot.size());
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("Storage switch to " + target.id() + " failed, rollback kept active backend " + activeBackend.id()
                        + ": " + ex.getMessage());
                return SwitchResult.failure("switch-failed: " + ex.getMessage());
            }
        } finally {
            switchLock.unlock();
        }
    }

    public void startHealthChecks() {
        if (healthCheckTask != null) {
            return;
        }
        startHealthCheck();
    }

    @Override
    public void init() {
        repository().init();
    }

    @Override
    public boolean ping() {
        return repository().ping();
    }

    @Override
    public List<LevelProfile> loadAll() {
        return repository().loadAll();
    }

    @Override
    public String backendId() {
        return activeBackend.id();
    }

    @Override
    public Optional<LevelProfile> load(UUID playerId) {
        return repository().load(playerId);
    }

    @Override
    public void save(LevelProfile profile) {
        repository().save(profile);
    }

    @Override
    public boolean setBossBarEnabled(UUID playerId, boolean enabled) {
        return repository().setBossBarEnabled(playerId, enabled);
    }

    @Override
    public boolean tryClaimProgressionKey(UUID playerId, String sourceKey, String claimKey) {
        return repository().tryClaimProgressionKey(playerId, sourceKey, claimKey);
    }

    @Override
    public int loadAdvancementSyncLevel(UUID playerId) {
        return repository().loadAdvancementSyncLevel(playerId);
    }

    @Override
    public void saveAdvancementSyncLevel(UUID playerId, int level) {
        repository().saveAdvancementSyncLevel(playerId, level);
    }

    @Override
    public MutationResult mutatePlayer(
            UUID playerId,
            MutationCommand command,
            LevelCurveCalculator levelCurveCalculator,
            LevelStateResolver levelStateResolver
    ) {
        ProfileRepository repository = repository();
        if (repository instanceof ProfileMutationRepository mutationRepository) {
            return mutationRepository.mutatePlayer(playerId, command, levelCurveCalculator, levelStateResolver);
        }
        throw new StorageUnavailableException(activeBackend.id(), false, "Active repository does not support mutatePlayer");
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
        return repository().appendClusterChange(playerId, sourceNodeId, points, level, bossBarEnabled, reason, changedAtEpochMs);
    }

    @Override
    public List<ClusterChangeEntry> fetchClusterChangesAfter(long changeId, String currentNodeId, int limit) {
        return repository().fetchClusterChangesAfter(changeId, currentNodeId, limit);
    }

    @Override
    public long findClusterReplayCursor(long replayWindowSeconds) {
        return repository().findClusterReplayCursor(replayWindowSeconds);
    }

    @Override
    public long latestClusterChangeId() {
        return repository().latestClusterChangeId();
    }

    @Override
    public long estimateClusterLagMs(long lastSeenChangeId, String currentNodeId) {
        return repository().estimateClusterLagMs(lastSeenChangeId, currentNodeId);
    }

    @Override
    public void close() {
        BukkitTask task = healthCheckTask;
        healthCheckTask = null;
        if (task != null) {
            task.cancel();
        }
        for (ProfileRepository repository : repositories.values()) {
            repository.close();
        }
    }

    private StorageBackend initializeStartupBackend() {
        StorageBackend preferred = settings.mode();
        try {
            repositories.get(preferred).init();
            repositories.get(preferred).ping();
            return preferred;
        } catch (RuntimeException primaryError) {
            if (!settings.fallbackEnabled() || preferred == settings.fallbackTo()) {
                throw primaryError;
            }

            StorageBackend fallback = settings.fallbackTo();
            try {
                repositories.get(fallback).init();
                repositories.get(fallback).ping();
                plugin.getLogger().warning(
                        "Primary storage '" + preferred.id() + "' unavailable, using fallback '" + fallback.id() + "'."
                );
                return fallback;
            } catch (RuntimeException fallbackError) {
                fallbackError.addSuppressed(primaryError);
                throw fallbackError;
            }
        }
    }

    private void startHealthCheck() {
        if (!settings.healthCheck().enabled()) {
            return;
        }
        long periodTicks = settings.healthCheck().intervalSeconds() * 20L;
        this.healthCheckTask = plugin.getServer().getScheduler().runTaskTimerAsynchronously(
                plugin,
                this::runHealthCheck,
                periodTicks,
                periodTicks
        );
    }

    private void runHealthCheck() {
        try {
            if (!repository().ping()) {
                logHealthWarning("Storage ping failed for backend=" + activeBackend.id());
            }
        } catch (RuntimeException ex) {
            logHealthWarning("Storage health check error on backend=" + activeBackend.id() + ": " + ex.getMessage());
        }
    }

    private void logHealthWarning(String message) {
        long now = System.currentTimeMillis();
        if (now - lastHealthWarnAt < 10_000L) {
            return;
        }
        lastHealthWarnAt = now;
        plugin.getLogger().warning(message);
    }

    private ProfileRepository repository() {
        ProfileRepository repository = repositories.get(activeBackend);
        if (repository == null) {
            throw new StorageUnavailableException("none", false, "No active storage backend configured");
        }
        return repository;
    }

    public record SwitchResult(
            boolean success,
            boolean alreadyActive,
            String backend,
            int migratedProfiles,
            String reason
    ) {
        public static SwitchResult success(String backend, int migratedProfiles) {
            return new SwitchResult(true, false, backend, migratedProfiles, "");
        }

        public static SwitchResult alreadyActive(String backend) {
            return new SwitchResult(true, true, backend, 0, "");
        }

        public static SwitchResult failure(String reason) {
            return new SwitchResult(false, false, "", 0, reason);
        }
    }
}
