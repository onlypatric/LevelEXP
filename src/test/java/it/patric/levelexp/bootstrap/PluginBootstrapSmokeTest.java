package it.patric.levelexp.bootstrap;

import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.progression.ProgressionSourceService;
import it.patric.levelexp.infrastructure.storage.StorageRouter;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PluginBootstrapSmokeTest {

    private ServerMock server;

    @BeforeEach
    void setup() {
        server = MockBukkit.mock();
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void shouldRegisterLevelExpServiceOnEnable() {
        LevelExpPlugin plugin = MockBukkit.load(LevelExpPlugin.class);

        assertNotNull(plugin.serviceRegistry());

        RegisteredServiceProvider<LevelExpService> provider = Bukkit.getServicesManager().getRegistration(LevelExpService.class);
        assertNotNull(provider);
        assertNotNull(provider.getProvider());

        RegisteredServiceProvider<ProgressionSourceService> progressionProvider =
                Bukkit.getServicesManager().getRegistration(ProgressionSourceService.class);
        assertNotNull(progressionProvider);
        assertNotNull(progressionProvider.getProvider());
    }

    @Test
    void shouldHandleEdgeOperationsWithoutThrowing() {
        MockBukkit.load(LevelExpPlugin.class);
        RegisteredServiceProvider<LevelExpService> provider = Bukkit.getServicesManager().getRegistration(LevelExpService.class);
        assertNotNull(provider);

        LevelExpService service = provider.getProvider();
        UUID playerId = UUID.randomUUID();

        assertNotNull(assertDoesNotThrow(() -> service.addPoints(playerId, 0L, "edge-add-zero")));
        assertNotNull(assertDoesNotThrow(() -> service.removePoints(playerId, -5L, "edge-remove-negative")));
        assertNotNull(assertDoesNotThrow(() -> service.setPoints(playerId, -99L, "edge-set-negative")));
        assertNotNull(assertDoesNotThrow(() -> service.setLevel(playerId, 0, "edge-level-zero", true)));
        assertNotNull(assertDoesNotThrow(() -> service.recompute(playerId, "edge-recompute")));
        assertDoesNotThrow(() -> service.setBossBarEnabled(playerId, false));
    }

    @Test
    void shouldSelectStorageRouteFromConfiguration() {
        LevelExpPlugin plugin = MockBukkit.load(LevelExpPlugin.class);

        YamlConfiguration sqliteConfig = new YamlConfiguration();
        sqliteConfig.set("storage.mode", "sqlite");
        StorageRouter sqliteRouter = new StorageRouter(plugin, sqliteConfig);
        assertEquals("sqlite", sqliteRouter.selectedStorage());
        sqliteRouter.close();

        YamlConfiguration fallbackConfig = new YamlConfiguration();
        fallbackConfig.set("storage.mode", "mysql");
        fallbackConfig.set("storage.fallback.enabled", true);
        fallbackConfig.set("storage.fallback.to", "sqlite");
        StorageRouter fallbackRouter = new StorageRouter(plugin, fallbackConfig);
        assertEquals("sqlite", fallbackRouter.selectedStorage());
        fallbackRouter.close();

        YamlConfiguration strictMysql = new YamlConfiguration();
        strictMysql.set("storage.mode", "mysql");
        strictMysql.set("storage.fallback.enabled", false);
        assertThrows(RuntimeException.class, () -> new StorageRouter(plugin, strictMysql));
    }
}
