package it.patric.levelexp.integration.cluster;

import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.core.port.ClusterChangeEntry;
import it.patric.levelexp.core.port.ProfileRepository;
import it.patric.levelexp.core.service.BossBarFacade;
import it.patric.levelexp.core.service.GuiFacade;
import it.patric.levelexp.core.service.MessageService;
import it.patric.levelexp.infrastructure.storage.StorageRouter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.plugin.java.JavaPlugin;

public class ClusterSyncManager {

    private enum Mode {
        DISABLED,
        DEGRADED,
        ACTIVE
    }

    private final JavaPlugin plugin;
    private final StorageRouter storageRouter;
    private final ProfileRepository profileRepository;
    private final LevelExpService levelExpService;
    private final BossBarFacade bossBarFacade;
    private final GuiFacade guiFacade;
    private final MessageService messageService;

    private volatile ClusterSettings settings;
    private volatile Mode mode = Mode.DISABLED;
    private volatile BukkitTask pollTask;
    private volatile long lastSeenChangeId = 0L;
    private volatile long lastLagMs = 0L;
    private volatile int lastBatchSize = 0;
    private volatile int lastReconcileCount = 0;
    private volatile long lastLagWarnAt = 0L;
    private volatile long lastMetricsLogAt = 0L;

    public ClusterSyncManager(
            JavaPlugin plugin,
            StorageRouter storageRouter,
            ProfileRepository profileRepository,
            LevelExpService levelExpService,
            BossBarFacade bossBarFacade,
            GuiFacade guiFacade,
            MessageService messageService
    ) {
        this.plugin = plugin;
        this.storageRouter = storageRouter;
        this.profileRepository = profileRepository;
        this.levelExpService = levelExpService;
        this.bossBarFacade = bossBarFacade;
        this.guiFacade = guiFacade;
        this.messageService = messageService;
        this.settings = ClusterSettings.from(plugin);
    }

    public synchronized void start() {
        this.settings = ClusterSettings.from(plugin);
        stopPolling();

        if (!settings.enabled()) {
            mode = Mode.DISABLED;
            return;
        }

        String backend = storageRouter.selectedStorage();
        if (!"mysql".equalsIgnoreCase(backend)) {
            if (settings.requireMysql() && !settings.degradedModeOnNonMysql()) {
                plugin.getLogger().severe("Cluster mode requires MySQL and degraded mode is disabled. Disabling plugin.");
                plugin.getServer().getPluginManager().disablePlugin(plugin);
                return;
            }
            mode = Mode.DEGRADED;
            plugin.getLogger().warning(messageService.raw(
                    "cluster-degraded-non-mysql",
                    "Cluster degraded: active backend is not MySQL."
            ));
            return;
        }

        mode = Mode.ACTIVE;
        lastSeenChangeId = Math.max(0L, profileRepository.findClusterReplayCursor(settings.startupReplayWindowSeconds()));
        plugin.getLogger().info(messageService.render(
                "cluster-enabled",
                java.util.Map.of(
                        "node", settings.nodeId(),
                        "backend", backend
                )
        ));
        pollTask = plugin.getServer().getScheduler().runTaskTimerAsynchronously(
                plugin,
                this::pollOnce,
                settings.softRealtimeSyncTicks(),
                settings.softRealtimeSyncTicks()
        );
    }

    public synchronized void stop() {
        stopPolling();
        mode = Mode.DISABLED;
    }

    public synchronized void onStorageBackendChanged() {
        start();
    }

    public ClusterSyncStatus status() {
        return new ClusterSyncStatus(
                mode.name().toLowerCase(Locale.ROOT),
                storageRouter.selectedStorage(),
                settings.nodeId(),
                lastSeenChangeId,
                lastLagMs,
                lastBatchSize,
                lastReconcileCount
        );
    }

    public boolean resyncPlayer(UUID playerId) {
        if (playerId == null) {
            return false;
        }
        Player player = Bukkit.getPlayer(playerId);
        if (player == null || !player.isOnline()) {
            return false;
        }
        LevelProfile profile = levelExpService.getProfile(playerId);
        bossBarFacade.applyProfile(profile);
        guiFacade.refreshIfOpen(playerId);
        return true;
    }

    private void stopPolling() {
        BukkitTask current = pollTask;
        pollTask = null;
        if (current != null) {
            current.cancel();
        }
    }

    private void pollOnce() {
        if (mode != Mode.ACTIVE) {
            return;
        }
        try {
            List<ClusterChangeEntry> changes = profileRepository.fetchClusterChangesAfter(
                    lastSeenChangeId,
                    settings.nodeId(),
                    settings.changeLogBatchSize()
            );
            lastBatchSize = changes.size();
            if (!changes.isEmpty()) {
                int reconciled = 0;
                long maxSeen = lastSeenChangeId;
                for (ClusterChangeEntry change : changes) {
                    maxSeen = Math.max(maxSeen, change.changeId());
                    Player player = Bukkit.getPlayer(change.playerId());
                    if (player == null || !player.isOnline()) {
                        continue;
                    }
                    reconciled++;
                    UUID playerId = change.playerId();
                    plugin.getServer().getScheduler().runTask(plugin, () -> resyncPlayer(playerId));
                }
                lastSeenChangeId = maxSeen;
                lastReconcileCount = reconciled;
                plugin.getLogger().info(
                        "cluster.poll.batch_size=" + changes.size()
                                + " cluster.reconcile.count=" + reconciled
                                + " cluster.last_seen_change_id=" + lastSeenChangeId
                );
            } else {
                lastReconcileCount = 0;
            }

            lastLagMs = profileRepository.estimateClusterLagMs(lastSeenChangeId, settings.nodeId());
            logMetricsIfNeeded();
            warnLagIfNeeded();
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Cluster poll failed: " + ex.getMessage());
        }
    }

    private void logMetricsIfNeeded() {
        long now = System.currentTimeMillis();
        if (now - lastMetricsLogAt < 10_000L) {
            return;
        }
        lastMetricsLogAt = now;
        plugin.getLogger().info(
                "cluster.poll.batch_size=" + lastBatchSize
                        + " cluster.poll.lag_ms=" + lastLagMs
                        + " cluster.reconcile.count=" + lastReconcileCount
                        + " cluster.degraded.active=" + (mode == Mode.DEGRADED)
        );
    }

    private void warnLagIfNeeded() {
        if (lastLagMs <= 5_000L) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastLagWarnAt < 10_000L) {
            return;
        }
        lastLagWarnAt = now;
        plugin.getLogger().warning(messageService.render(
                "cluster-sync-lag-warning",
                java.util.Map.of("lag_ms", String.valueOf(lastLagMs))
        ));
    }
}
