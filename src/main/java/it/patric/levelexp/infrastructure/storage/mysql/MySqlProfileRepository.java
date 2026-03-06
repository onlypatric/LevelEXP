package it.patric.levelexp.infrastructure.storage.mysql;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import it.patric.levelexp.infrastructure.storage.StorageSettings;
import it.patric.levelexp.infrastructure.storage.jdbc.AbstractJdbcProfileRepository;
import it.patric.levelexp.infrastructure.storage.jdbc.RetryExecutor;
import it.patric.levelexp.infrastructure.storage.jdbc.StorageExceptionTranslator;
import org.bukkit.plugin.java.JavaPlugin;

public class MySqlProfileRepository extends AbstractJdbcProfileRepository {

    private final StorageSettings.MysqlSettings mysql;

    public MySqlProfileRepository(JavaPlugin plugin,
                                  StorageSettings.MysqlSettings mysql,
                                  RetryExecutor retryExecutor,
                                  StorageExceptionTranslator exceptionTranslator) {
        super(plugin, "mysql", retryExecutor, exceptionTranslator);
        this.mysql = mysql;
    }

    @Override
    protected HikariDataSource buildDataSource() {
        HikariConfig config = new HikariConfig();
        String jdbcUrl = "jdbc:mysql://" + mysql.host() + ":" + mysql.port() + "/" + mysql.database()
                + "?useSSL=" + mysql.useSsl() + "&allowPublicKeyRetrieval=true&serverTimezone=UTC";
        config.setJdbcUrl(jdbcUrl);
        config.setUsername(mysql.username());
        config.setPassword(mysql.password());
        config.setPoolName("LevelEXP-MySQL");
        config.setMaximumPoolSize(mysql.maxPoolSize());
        config.setMinimumIdle(mysql.minIdle());
        config.setConnectionTimeout(mysql.connectionTimeoutMs());
        config.setIdleTimeout(mysql.idleTimeoutMs());
        config.setMaxLifetime(mysql.maxLifetimeMs());
        config.setInitializationFailTimeout(-1);
        config.addDataSourceProperty("cachePrepStmts", "true");
        config.addDataSourceProperty("prepStmtCacheSize", "250");
        config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        return new HikariDataSource(config);
    }

    @Override
    protected String upsertSql() {
        return """
                INSERT INTO levelexp_profiles (player_uuid, points, bossbar_enabled, updated_at_epoch_ms)
                VALUES (?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    points = VALUES(points),
                    bossbar_enabled = VALUES(bossbar_enabled),
                    updated_at_epoch_ms = VALUES(updated_at_epoch_ms)
                """;
    }

    @Override
    protected String progressionClaimSql() {
        return """
                INSERT IGNORE INTO levelexp_progression_claims (player_uuid, source_key, claim_key, claimed_at_epoch_ms)
                VALUES (?, ?, ?, ?)
                """;
    }

    @Override
    protected String ensureProfileForClaimSql() {
        return """
                INSERT INTO levelexp_profiles (player_uuid, points, bossbar_enabled, updated_at_epoch_ms)
                VALUES (?, 0, true, ?)
                ON DUPLICATE KEY UPDATE player_uuid = player_uuid
                """;
    }

    @Override
    protected String seedProfileSql() {
        return """
                INSERT INTO levelexp_profiles (player_uuid, points, bossbar_enabled, updated_at_epoch_ms)
                VALUES (?, 0, true, ?)
                ON DUPLICATE KEY UPDATE player_uuid = player_uuid
                """;
    }

    @Override
    protected String selectProfileForUpdateSql() {
        return """
                SELECT points, bossbar_enabled
                FROM levelexp_profiles
                WHERE player_uuid = ?
                FOR UPDATE
                """;
    }

    @Override
    protected String insertRewardIfAbsentSql() {
        return """
                INSERT IGNORE INTO levelexp_rewards_awarded (player_uuid, level, awarded_at_epoch_ms)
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
                    change_id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    player_uuid VARCHAR(36) NOT NULL,
                    source_node_id VARCHAR(80) NOT NULL,
                    points BIGINT NOT NULL,
                    level INT NOT NULL,
                    bossbar_enabled BOOLEAN NOT NULL,
                    reason VARCHAR(255) NOT NULL,
                    changed_at_epoch_ms BIGINT NOT NULL
                )
                """;
    }

    @Override
    protected String migrationBackendId() {
        return "mysql";
    }
}
