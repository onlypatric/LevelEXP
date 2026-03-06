package it.patric.levelexp.integration.uaa;

import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.api.model.LevelProgressSnapshot;
import it.patric.levelexp.api.reward.RewardCallback;
import it.patric.levelexp.core.port.ProfileRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UltimateAdvancementBridgeTest {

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
    void levelUpShouldGrantAllTraversedLevelsAndMilestones() {
        FakeRepository repository = new FakeRepository();
        FakeLevelService levelService = new FakeLevelService(Map.of());
        CapturingAdvancementService advancementService = new CapturingAdvancementService();
        PlayerMock player = server.addPlayer("tester");

        UltimateAdvancementBridge bridge = new UltimateAdvancementBridge(
                plugin,
                levelService,
                repository,
                settings(),
                advancementService
        );

        LevelProgressSnapshot snapshot = new LevelProgressSnapshot(
                player.getUniqueId(),
                0,
                0,
                8,
                12,
                0,
                0,
                0,
                "test"
        );
        bridge.onLevelUp(snapshot);

        assertTrue(advancementService.keys.contains("levelexp:level_9"));
        assertTrue(advancementService.keys.contains("levelexp:level_10"));
        assertTrue(advancementService.keys.contains("levelexp:level_11"));
        assertTrue(advancementService.keys.contains("levelexp:level_12"));
        assertTrue(advancementService.keys.contains("levelexp:milestone_10"));
        assertEquals(12, repository.loadAdvancementSyncLevel(player.getUniqueId()));
    }

    @Test
    void retroSyncShouldGrantMissingLevelsFromStoredSyncPoint() {
        FakeRepository repository = new FakeRepository();
        CapturingAdvancementService advancementService = new CapturingAdvancementService();
        PlayerMock player = server.addPlayer("tester");
        repository.saveAdvancementSyncLevel(player.getUniqueId(), 28);

        FakeLevelService levelService = new FakeLevelService(Map.of(player.getUniqueId(), 30));
        UltimateAdvancementBridge bridge = new UltimateAdvancementBridge(
                plugin,
                levelService,
                repository,
                settings(),
                advancementService
        );

        bridge.retroSync(player);

        assertTrue(advancementService.keys.contains("levelexp:level_29"));
        assertTrue(advancementService.keys.contains("levelexp:level_30"));
        assertEquals(30, repository.loadAdvancementSyncLevel(player.getUniqueId()));
    }

    @Test
    void missingUaaShouldNotCrashAndShouldKeepSyncState() {
        FakeRepository repository = new FakeRepository();
        PlayerMock player = server.addPlayer("tester");
        FakeLevelService levelService = new FakeLevelService(Map.of(player.getUniqueId(), 3));

        UltimateAdvancementBridge bridge = new UltimateAdvancementBridge(plugin, levelService, repository);
        bridge.initialize();
        bridge.onLevelUp(new LevelProgressSnapshot(player.getUniqueId(), 0, 0, 1, 3, 0, 0, 0, "test"));

        assertEquals(3, repository.loadAdvancementSyncLevel(player.getUniqueId()));
    }

    private AdvancementsConfigLoader.AdvancementsSettings settings() {
        return new AdvancementsConfigLoader.AdvancementsSettings(
                true,
                "uaa",
                1000,
                true,
                Set.of(10, 25, 50, 75, 100),
                new AdvancementsConfigLoader.AdvancementTemplate("Level {level}", "", "task", "experience_bottle"),
                new AdvancementsConfigLoader.AdvancementTemplate("Milestone {level}", "", "challenge", "nether_star")
        );
    }

    private static final class CapturingAdvancementService implements AdvancementService {
        private final List<String> keys = new ArrayList<>();

        @Override
        public boolean available() {
            return true;
        }

        @Override
        public void grantLevel(org.bukkit.entity.Player player, int level, String key, String title, String frame, String iconMaterial) {
            keys.add(key);
        }
    }

    private static final class FakeRepository implements ProfileRepository {
        private final ConcurrentMap<UUID, Integer> syncByPlayer = new ConcurrentHashMap<>();

        @Override
        public java.util.Optional<LevelProfile> load(UUID playerId) {
            return java.util.Optional.empty();
        }

        @Override
        public void save(LevelProfile profile) {
            // no-op
        }

        @Override
        public boolean setBossBarEnabled(UUID playerId, boolean enabled) {
            return true;
        }

        @Override
        public int loadAdvancementSyncLevel(UUID playerId) {
            return syncByPlayer.getOrDefault(playerId, 0);
        }

        @Override
        public void saveAdvancementSyncLevel(UUID playerId, int level) {
            syncByPlayer.merge(playerId, Math.max(0, level), Math::max);
        }
    }

    private static final class FakeLevelService implements LevelExpService {
        private final Map<UUID, Integer> levels;

        private FakeLevelService(Map<UUID, Integer> levels) {
            this.levels = levels;
        }

        @Override
        public LevelProfile getProfile(UUID playerId) {
            int level = levels.getOrDefault(playerId, 1);
            return new LevelProfile(playerId, 0L, level, 0L, 0L, true, Set.of());
        }

        @Override
        public LevelProgressSnapshot addPoints(UUID playerId, long amount, String reason) {
            throw new UnsupportedOperationException();
        }

        @Override
        public LevelProgressSnapshot removePoints(UUID playerId, long amount, String reason) {
            throw new UnsupportedOperationException();
        }

        @Override
        public LevelProgressSnapshot setPoints(UUID playerId, long absolutePoints, String reason) {
            throw new UnsupportedOperationException();
        }

        @Override
        public LevelProgressSnapshot setLevel(UUID playerId, int level, String reason, boolean recalcPoints) {
            throw new UnsupportedOperationException();
        }

        @Override
        public LevelProgressSnapshot recompute(UUID playerId, String reason) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean setBossBarEnabled(UUID playerId, boolean enabled) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void registerRewardCallback(String key, RewardCallback callback) {
            throw new UnsupportedOperationException();
        }
    }
}
