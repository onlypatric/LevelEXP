package it.patric.levelexp.infrastructure.storage.jdbc;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import it.patric.levelexp.LevelExpPlugin;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MigrationRunnerTest {

    @TempDir
    Path tempDir;

    private LevelExpPlugin plugin;

    @BeforeEach
    void setup() {
        MockBukkit.mock();
        plugin = MockBukkit.load(LevelExpPlugin.class);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void shouldApplyMigrationOnlyOnce() throws Exception {
        Path dbPath = tempDir.resolve("migration-runner.db");
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:sqlite:" + dbPath.toAbsolutePath());
        config.setMaximumPoolSize(1);
        config.setMinimumIdle(1);
        config.setInitializationFailTimeout(-1);

        try (HikariDataSource dataSource = new HikariDataSource(config)) {
            MigrationRunner runner = new MigrationRunner(plugin, "sqlite", dataSource, new SchemaVersionDao());
            runner.migrate();
            runner.migrate();

            try (Connection connection = dataSource.getConnection();
                 PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) AS c FROM levelexp_schema_version");
                 ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                assertEquals(4, resultSet.getInt("c"));
            }
        }
    }
}
