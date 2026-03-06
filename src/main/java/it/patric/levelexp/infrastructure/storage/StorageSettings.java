package it.patric.levelexp.infrastructure.storage;

import java.io.File;
import java.util.List;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public record StorageSettings(
        StorageBackend mode,
        boolean fallbackEnabled,
        StorageBackend fallbackTo,
        RetrySettings retry,
        HealthCheckSettings healthCheck,
        MysqlSettings mysql,
        SqliteSettings sqlite
) {
    public static StorageSettings from(JavaPlugin plugin, FileConfiguration config) {
        StorageBackend mode = StorageBackend.fromId(config.getString("storage.mode", "mysql"))
                .orElse(StorageBackend.MYSQL);
        boolean fallbackEnabled = config.getBoolean("storage.fallback.enabled", true);
        StorageBackend fallbackTo = StorageBackend.fromId(config.getString("storage.fallback.to", "sqlite"))
                .orElse(StorageBackend.SQLITE);

        RetrySettings retry = new RetrySettings(
                config.getBoolean("storage.retry.enabled", true),
                Math.max(1, config.getInt("storage.retry.max_attempts", 3)),
                parseBackoff(config)
        );

        HealthCheckSettings healthCheck = new HealthCheckSettings(
                config.getBoolean("storage.health_check.enabled", true),
                Math.max(5L, config.getLong("storage.health_check.interval_seconds", 30L))
        );

        MysqlSettings mysql = new MysqlSettings(
                config.getString("storage.mysql.host", "127.0.0.1"),
                config.getInt("storage.mysql.port", 3306),
                config.getString("storage.mysql.database", "levelexp"),
                config.getString("storage.mysql.username", "root"),
                config.getString("storage.mysql.password", "password"),
                config.getBoolean("storage.mysql.use_ssl", false),
                Math.max(1, config.getInt("storage.mysql.pool.maximum_pool_size", 10)),
                Math.max(0, config.getInt("storage.mysql.pool.minimum_idle", 2)),
                Math.max(1000L, config.getLong("storage.mysql.pool.connection_timeout_ms", 5000L)),
                Math.max(10_000L, config.getLong("storage.mysql.pool.idle_timeout_ms", 600_000L)),
                Math.max(30_000L, config.getLong("storage.mysql.pool.max_lifetime_ms", 1_800_000L))
        );

        String rawFile = config.getString("storage.sqlite.file", "levelexp.db");
        File sqliteFile = new File(rawFile);
        if (!sqliteFile.isAbsolute()) {
            sqliteFile = new File(plugin.getDataFolder(), rawFile);
        }
        SqliteSettings sqlite = new SqliteSettings(
                sqliteFile,
                Math.max(500L, config.getLong("storage.sqlite.busy_timeout_ms", 5000L)),
                config.getString("storage.sqlite.journal_mode", "WAL"),
                config.getString("storage.sqlite.synchronous", "NORMAL")
        );

        return new StorageSettings(mode, fallbackEnabled, fallbackTo, retry, healthCheck, mysql, sqlite);
    }

    private static List<Long> parseBackoff(FileConfiguration config) {
        List<Integer> configured = config.getIntegerList("storage.retry.backoff_ms");
        if (configured == null || configured.isEmpty()) {
            return List.of(100L, 250L, 500L);
        }
        return configured.stream()
                .map(value -> Math.max(1, value))
                .map(Integer::longValue)
                .toList();
    }

    public record RetrySettings(boolean enabled, int maxAttempts, List<Long> backoffMs) {
        public RetrySettings {
            backoffMs = backoffMs == null || backoffMs.isEmpty() ? List.of(100L, 250L, 500L) : List.copyOf(backoffMs);
            maxAttempts = Math.max(1, maxAttempts);
        }
    }

    public record HealthCheckSettings(boolean enabled, long intervalSeconds) {
    }

    public record MysqlSettings(
            String host,
            int port,
            String database,
            String username,
            String password,
            boolean useSsl,
            int maxPoolSize,
            int minIdle,
            long connectionTimeoutMs,
            long idleTimeoutMs,
            long maxLifetimeMs
    ) {
    }

    public record SqliteSettings(
            File file,
            long busyTimeoutMs,
            String journalMode,
            String synchronous
    ) {
    }
}
