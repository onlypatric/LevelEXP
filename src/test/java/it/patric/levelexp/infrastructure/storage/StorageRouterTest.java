package it.patric.levelexp.infrastructure.storage;

import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import it.patric.levelexp.core.domain.LevelStateResolver;
import it.patric.levelexp.core.port.ProfileMutationRepository;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageRouterTest {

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
    void shouldFallbackToSqliteWhenMysqlUnavailableAtStartup() {
        YamlConfiguration config = baseConfig(tempDir.resolve("router-a.db"));
        config.set("storage.mode", "mysql");
        config.set("storage.fallback.enabled", true);
        config.set("storage.fallback.to", "sqlite");
        config.set("storage.mysql.host", "127.0.0.1");
        config.set("storage.mysql.port", 1);
        config.set("storage.mysql.pool.connection_timeout_ms", 1000);

        StorageRouter router = new StorageRouter(plugin, config);
        assertEquals("sqlite", router.selectedStorage());
        router.close();
    }

    @Test
    void shouldRollbackSwitchWhenTargetBackendFails() {
        YamlConfiguration config = baseConfig(tempDir.resolve("router-b.db"));
        config.set("storage.mode", "sqlite");
        config.set("storage.mysql.host", "127.0.0.1");
        config.set("storage.mysql.port", 1);
        config.set("storage.mysql.pool.connection_timeout_ms", 1000);

        StorageRouter router = new StorageRouter(plugin, config);
        UUID playerId = UUID.randomUUID();
        router.save(new LevelProfile(playerId, 321L, 1, 0L, 0L, true, Set.of(3)));

        StorageRouter.SwitchResult result = router.switchTo(StorageBackend.MYSQL);
        assertFalse(result.success());
        assertEquals("sqlite", router.selectedStorage());
        assertTrue(router.load(playerId).isPresent());
        assertEquals(321L, router.load(playerId).orElseThrow().points());

        router.close();
    }

    @Test
    void shouldHandleNullAndAlreadyActiveSwitchRequests() {
        YamlConfiguration config = baseConfig(tempDir.resolve("router-c.db"));
        StorageRouter router = new StorageRouter(plugin, config);

        StorageRouter.SwitchResult nullResult = router.switchTo(null);
        assertFalse(nullResult.success());
        assertEquals("invalid-target", nullResult.reason());

        StorageRouter.SwitchResult already = router.switchTo(StorageBackend.SQLITE);
        assertTrue(already.success());
        assertTrue(already.alreadyActive());
        assertEquals("sqlite", already.backend());
        router.close();
    }

    @Test
    void shouldFailStartupWhenFallbackDisabledAndPrimaryUnavailable() {
        YamlConfiguration config = baseConfig(tempDir.resolve("router-d.db"));
        config.set("storage.mode", "mysql");
        config.set("storage.fallback.enabled", false);
        config.set("storage.mysql.host", "127.0.0.1");
        config.set("storage.mysql.port", 1);
        config.set("storage.mysql.pool.connection_timeout_ms", 1000);

        assertThrows(RuntimeException.class, () -> new StorageRouter(plugin, config));
    }

    @Test
    void shouldDelegateMutationAndClusterMethods() {
        YamlConfiguration config = baseConfig(tempDir.resolve("router-e.db"));
        StorageRouter router = new StorageRouter(plugin, config);
        UUID playerId = UUID.randomUUID();
        LevelCurveCalculator curve = new LevelCurveCalculator(100L, 1.2D);
        LevelStateResolver resolver = new LevelStateResolver(curve, 0);

        ProfileMutationRepository.MutationResult result = router.mutatePlayer(
                playerId,
                ProfileMutationRepository.MutationCommand.addPoints(25L, "router-test", true),
                curve,
                resolver
        );
        assertEquals(25L, result.afterProfile().points());

        long changeId = router.appendClusterChange(
                playerId,
                "node-a",
                result.afterProfile().points(),
                result.afterProfile().level(),
                result.afterProfile().bossBarEnabled(),
                "router-change",
                System.currentTimeMillis()
        );
        assertTrue(changeId > 0L);
        assertFalse(router.fetchClusterChangesAfter(0L, "node-b", 5).isEmpty());
        assertTrue(router.latestClusterChangeId() >= changeId);
        assertTrue(router.findClusterReplayCursor(30L) >= 0L);
        assertTrue(router.estimateClusterLagMs(0L, "node-b") >= 0L);
        assertFalse(router.loadAll().isEmpty());

        router.close();
    }

    private YamlConfiguration baseConfig(Path sqlitePath) {
        YamlConfiguration config = new YamlConfiguration();
        config.set("storage.mode", "sqlite");
        config.set("storage.fallback.enabled", true);
        config.set("storage.fallback.to", "sqlite");
        config.set("storage.retry.enabled", true);
        config.set("storage.retry.max_attempts", 3);
        config.set("storage.retry.backoff_ms", java.util.List.of(1, 1, 1));
        config.set("storage.health_check.enabled", false);
        config.set("storage.sqlite.file", sqlitePath.toAbsolutePath().toString());
        return config;
    }
}
