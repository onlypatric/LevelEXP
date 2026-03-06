package it.patric.levelexp.integration.cluster;

import java.util.Locale;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public record ClusterSettings(
        boolean enabled,
        String nodeId,
        long softRealtimeSyncTicks,
        int changeLogBatchSize,
        long startupReplayWindowSeconds,
        boolean requireMysql,
        boolean degradedModeOnNonMysql
) {

    public static ClusterSettings from(JavaPlugin plugin) {
        FileConfiguration config = plugin.getConfig();
        boolean enabled = config.getBoolean("cluster.enabled", true);
        String nodeId = resolveNodeId(config.getString("cluster.node_id", "auto"));
        long syncTicks = Math.max(20L, config.getLong("cluster.soft_realtime_sync_ticks", 100L));
        int batchSize = Math.max(1, config.getInt("cluster.change_log_batch_size", 500));
        long replayWindowSeconds = Math.max(1L, config.getLong("cluster.startup_replay_window_seconds", 30L));
        boolean requireMysql = config.getBoolean("cluster.require_mysql", true);
        boolean degraded = config.getBoolean("cluster.degraded_mode_on_non_mysql", true);
        return new ClusterSettings(enabled, nodeId, syncTicks, batchSize, replayWindowSeconds, requireMysql, degraded);
    }

    private static String resolveNodeId(String configured) {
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
        return "node-" + Integer.toHexString((int) (System.currentTimeMillis() & 0xFFFF)).toLowerCase(Locale.ROOT);
    }
}
