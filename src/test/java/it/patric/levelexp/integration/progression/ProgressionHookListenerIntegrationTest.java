package it.patric.levelexp.integration.progression;

import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.api.model.LevelProgressSnapshot;
import it.patric.levelexp.api.reward.RewardCallback;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import it.patric.levelexp.core.port.ProfileRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.entity.WitherMock;
import org.mockbukkit.mockbukkit.entity.ZombieMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProgressionHookListenerIntegrationTest {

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
    void shouldAwardBossKillAndRareOreAndFishing() {
        CapturingLevelExpService levelService = new CapturingLevelExpService();
        ProgressionSourceServiceImpl progressionService = new ProgressionSourceServiceImpl(
                plugin,
                levelService,
                new ClaimingProfileRepository(),
                new LevelCurveCalculator(100, 1.2),
                testConfig(),
                new ProgressionReasonBuilder(),
                new ProgressionPolicyEngine(testConfig(), new ProgressionRateLimiterRegistry(), new ProgressionReasonBuilder()),
                new PlayerActivityTracker()
        );
        ProgressionHookListener listener = new ProgressionHookListener(plugin, progressionService, new MobClassifier(testConfig().mobClassification()));

        PlayerMock killer = server.addPlayer("killer");
        WitherMock wither = new WitherMock(server, UUID.randomUUID());
        wither.setKiller(killer);
        listener.onKill(new EntityDeathEvent(wither, DamageSource.builder(DamageType.GENERIC).build(), new ArrayList<>()));

        Location location = killer.getLocation();
        location.getBlock().setType(Material.DIAMOND_ORE);
        listener.onBlockBreak(new BlockBreakEvent(location.getBlock(), killer));

        listener.onFish(new PlayerFishEvent(killer, null, null, PlayerFishEvent.State.CAUGHT_FISH));

        assertEquals(3, levelService.reasons().size());
        assertTrue(levelService.reasons().get(0).startsWith("hook:mob_boss_kill"));
        assertTrue(levelService.reasons().get(1).startsWith("hook:progress_mine_rare_ores"));
        assertTrue(levelService.reasons().get(2).startsWith("hook:progress_harvest_or_fish"));

        listener.stop();
    }

    @Test
    void shouldRouteHostileKillToHostileSource() {
        CapturingLevelExpService levelService = new CapturingLevelExpService();
        ProgressionSourceServiceImpl progressionService = new ProgressionSourceServiceImpl(
                plugin,
                levelService,
                new ClaimingProfileRepository(),
                new LevelCurveCalculator(100, 1.2),
                testConfig(),
                new ProgressionReasonBuilder(),
                new ProgressionPolicyEngine(testConfig(), new ProgressionRateLimiterRegistry(), new ProgressionReasonBuilder()),
                new PlayerActivityTracker()
        );
        ProgressionHookListener listener = new ProgressionHookListener(plugin, progressionService, new MobClassifier(testConfig().mobClassification()));

        PlayerMock killer = server.addPlayer("killer");
        ZombieMock zombie = new ZombieMock(server, UUID.randomUUID());
        zombie.setKiller(killer);
        listener.onKill(new EntityDeathEvent(zombie, DamageSource.builder(DamageType.GENERIC).build(), new ArrayList<>()));

        assertEquals(1, levelService.reasons().size());
        assertTrue(levelService.reasons().get(0).startsWith("hook:mob_hostile_kill"));

        listener.stop();
    }

    private ProgressionConfigModel testConfig() {
        return new ProgressionConfigModel(
                true,
                "grind_slow",
                new ProgressionConfigModel.GlobalSettings(
                        1.0,
                        new ProgressionConfigModel.AntiSpamSettings(true, 200, 300, 0.2, 6000, 900, Set.of("CREATIVE", "SPECTATOR"), Set.of()),
                        300,
                        90
                ),
                Map.ofEntries(
                        Map.entry("mob.boss_kill", source(120, 50, 100)),
                        Map.entry("mob.hostile_kill", source(5, 50, 75)),
                        Map.entry("mob.passive_kill", source(2, 25, 50)),
                        Map.entry("progress.mine_rare_ores", new ProgressionConfigModel.SourceSettings(
                                true, 4, 25, 50, 0, 100, 100, 1,
                                "material", "", new ProgressionConfigModel.SourceFilters(Set.of("diamond_ore"), Set.of(), Set.of()), true, false
                        )),
                        Map.entry("progress.harvest_or_fish", source(2, 25, 50)),
                        Map.entry("progress.new_biome", new ProgressionConfigModel.SourceSettings(
                                true, 1, 0, 0, 0, 1, 1, 1,
                                "dynamic", "", ProgressionConfigModel.SourceFilters.empty(), false, true
                        )),
                        Map.entry("progress.playtime_active", source(6, 50, 75)),
                        Map.entry("survival.villager_trade", source(3, 50, 60)),
                        Map.entry("survival.trial_vault_open", source(45, 50, 75)),
                        Map.entry("progress.netherite_upgrade", source(40, 25, 50)),
                        Map.entry("progress.enchant_table_use", source(4, 25, 50)),
                        Map.entry("progress.anvil_use", source(3, 25, 50)),
                        Map.entry("mob.passive_breed", source(3, 25, 50))
                ),
                ProgressionConfigModel.MobClassification.defaults()
        );
    }

    private ProgressionConfigModel.SourceSettings source(long base, int backoff, int hardCap) {
        return new ProgressionConfigModel.SourceSettings(
                true,
                base,
                backoff,
                hardCap,
                0,
                100,
                100,
                1,
                "dynamic",
                "",
                ProgressionConfigModel.SourceFilters.empty(),
                false,
                false
        );
    }

    private static class ClaimingProfileRepository implements ProfileRepository {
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
        public boolean tryClaimProgressionKey(UUID playerId, String sourceKey, String claimKey) {
            return true;
        }
    }

    private static class CapturingLevelExpService implements LevelExpService {
        private final List<String> reasons = new CopyOnWriteArrayList<>();
        private final Map<UUID, Long> points = new ConcurrentHashMap<>();

        @Override
        public LevelProfile getProfile(UUID playerId) {
            return new LevelProfile(playerId, points.getOrDefault(playerId, 0L), 10, 0, 0, true, Set.of());
        }

        @Override
        public LevelProgressSnapshot addPoints(UUID playerId, long amount, String reason) {
            long old = points.getOrDefault(playerId, 0L);
            long next = old + amount;
            points.put(playerId, next);
            reasons.add(reason);
            return new LevelProgressSnapshot(playerId, old, next, 10, 10, 0, 0, 0, reason);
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

        List<String> reasons() {
            return reasons;
        }
    }
}
