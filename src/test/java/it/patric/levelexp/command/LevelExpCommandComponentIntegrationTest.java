package it.patric.levelexp.command;

import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.api.model.LevelProgressSnapshot;
import it.patric.levelexp.api.reward.RewardCallback;
import it.patric.levelexp.infrastructure.storage.StorageUnavailableException;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.command.ConsoleCommandSenderMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevelExpCommandComponentIntegrationTest {

    private ServerMock server;
    private LevelExpPlugin plugin;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(LevelExpPlugin.class);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void rootCommandShouldOpenGuiForPlayerOrShowFallbackMessage() {
        PlayerMock player = server.addPlayer();
        assertTrue(player.performCommand("levelexp"));

        boolean guiOpened = plugin.serviceRegistry()
                .levelProfileGuiController()
                .hasTrackedSession(player.getUniqueId());
        Component feedback = player.nextComponentMessage();
        assertTrue(guiOpened || feedback != null);
    }

    @Test
    void rootCommandShouldShowHelpForConsole() {
        ConsoleCommandSenderMock console = (ConsoleCommandSenderMock) server.getConsoleSender();
        assertTrue(server.dispatchCommand(console, "levelexp"));
        assertNotNull(console.nextComponentMessage());
    }

    @Test
    void addCommandShouldShowStorageUnavailableWhenServiceThrows() {
        PlayerMock player = server.addPlayer("alice");
        LevelExpCommandComponent failingComponent = new LevelExpCommandComponent(
                plugin,
                new ThrowingLevelExpService("mysql"),
                plugin.serviceRegistry().storageRouter(),
                plugin.serviceRegistry().guiFacade(),
                plugin.serviceRegistry().levelProfileDialogController(),
                plugin.serviceRegistry().messageService(),
                plugin.serviceRegistry().clusterSyncManager()
        );
        assertNotNull(plugin.getCommand("levelexp"));
        plugin.getCommand("levelexp").setExecutor(failingComponent);
        plugin.getCommand("levelexp").setTabCompleter(failingComponent);

        assertTrue(player.performCommand("levelexp add alice 10"));
        Component feedback = player.nextComponentMessage();
        assertNotNull(feedback);
        String plain = PlainTextComponentSerializer.plainText().serialize(feedback);
        assertTrue(plain.contains("Storage non disponibile"));
        assertTrue(plain.contains("mysql"));
    }

    @Test
    void clusterCommandsShouldBeAvailableForAdmin() {
        PlayerMock admin = server.addPlayer("admin");
        admin.setOp(true);

        assertTrue(admin.performCommand("levelexp cluster status"));
        Component status = admin.nextComponentMessage();
        assertNotNull(status);

        assertTrue(admin.performCommand("levelexp cluster resync admin"));
        Component resync = admin.nextComponentMessage();
        assertNotNull(resync);
    }

    private static final class ThrowingLevelExpService implements LevelExpService {

        private final String backend;

        private ThrowingLevelExpService(String backend) {
            this.backend = backend;
        }

        @Override
        public LevelProfile getProfile(UUID playerId) {
            return LevelProfile.empty(playerId);
        }

        @Override
        public LevelProgressSnapshot addPoints(UUID playerId, long amount, String reason) {
            throw new StorageUnavailableException(backend, true, "forced-test");
        }

        @Override
        public LevelProgressSnapshot removePoints(UUID playerId, long amount, String reason) {
            throw new StorageUnavailableException(backend, true, "forced-test");
        }

        @Override
        public LevelProgressSnapshot setPoints(UUID playerId, long absolutePoints, String reason) {
            throw new StorageUnavailableException(backend, true, "forced-test");
        }

        @Override
        public LevelProgressSnapshot setLevel(UUID playerId, int level, String reason, boolean recalcPoints) {
            throw new UnsupportedOperationException();
        }

        @Override
        public LevelProgressSnapshot recompute(UUID playerId, String reason) {
            throw new StorageUnavailableException(backend, true, "forced-test");
        }

        @Override
        public boolean setBossBarEnabled(UUID playerId, boolean enabled) {
            throw new StorageUnavailableException(backend, true, "forced-test");
        }

        @Override
        public void registerRewardCallback(String key, RewardCallback callback) {
            throw new UnsupportedOperationException();
        }
    }
}
