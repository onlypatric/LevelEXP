package it.patric.levelexp.integration.vanilla;

import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.api.model.LevelProgressSnapshot;
import it.patric.levelexp.api.reward.RewardCallback;
import it.patric.levelexp.infrastructure.storage.StorageUnavailableException;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.lang.reflect.Field;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.FurnaceExtractEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.entity.ZombieMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VanillaHookListenerIntegrationTest {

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
    void killShouldAssignExtendedReason() {
        CapturingLevelExpService service = new CapturingLevelExpService();
        VanillaHookListener listener = new VanillaHookListener(plugin, service, baseConfig());

        PlayerMock killer = server.addPlayer("killer");
        ZombieMock zombie = new ZombieMock(server, UUID.randomUUID());
        zombie.setKiller(killer);
        EntityDeathEvent deathEvent = new EntityDeathEvent(
                zombie,
                DamageSource.builder(DamageType.GENERIC).build(),
                new ArrayList<>()
        );

        listener.onKill(deathEvent);

        assertEquals(1, service.calls());
        assertEquals(10L, service.lastAmount());
        assertEquals("hook:kill:zombie", service.lastReason());
    }

    @Test
    void blockBreakSpamShouldApplyReductionAndRejectAfterHardCap() {
        CapturingLevelExpService service = new CapturingLevelExpService();
        VanillaHookListener listener = new VanillaHookListener(plugin, service, configWithLowCaps());
        PlayerMock player = server.addPlayer("miner");
        Block block = blockAtPlayer(player, Material.STONE);

        listener.onBlockBreak(new BlockBreakEvent(block, player));
        listener.onBlockBreak(new BlockBreakEvent(block, player));
        listener.onBlockBreak(new BlockBreakEvent(block, player));

        assertEquals(2, service.calls());
        assertEquals(10L, service.amounts().get(0));
        assertEquals(5L, service.amounts().get(1));
    }

    @Test
    void fishingShouldOnlyAwardOnCaughtFish() {
        CapturingLevelExpService service = new CapturingLevelExpService();
        VanillaHookListener listener = new VanillaHookListener(plugin, service, baseConfig());
        PlayerMock player = server.addPlayer("fisher");

        listener.onFish(new PlayerFishEvent(player, null, null, PlayerFishEvent.State.FISHING));
        listener.onFish(new PlayerFishEvent(player, null, null, PlayerFishEvent.State.CAUGHT_FISH));

        assertEquals(1, service.calls());
        assertEquals("hook:fishing:caught_fish", service.lastReason());
    }

    @Test
    void smeltingShouldUseSubtypeInReason() {
        CapturingLevelExpService service = new CapturingLevelExpService();
        VanillaHookListener listener = new VanillaHookListener(plugin, service, baseConfig());
        PlayerMock player = server.addPlayer("crafter");

        Block furnace = blockAtPlayer(player, Material.FURNACE);
        listener.onSmeltExtract(new FurnaceExtractEvent(
                player,
                furnace,
                new ItemStack(Material.IRON_INGOT),
                1,
                0
        ));

        assertEquals(1, service.calls());
        assertEquals("hook:smelting:iron_ingot", service.reasons().get(0));
    }

    @Test
    void creativeGamemodeShouldBeIgnored() {
        CapturingLevelExpService service = new CapturingLevelExpService();
        VanillaHookListener listener = new VanillaHookListener(plugin, service, baseConfig());
        PlayerMock player = server.addPlayer("creative");
        player.setGameMode(GameMode.CREATIVE);

        listener.onBlockBreak(new BlockBreakEvent(blockAtPlayer(player, Material.STONE), player));

        assertEquals(0, service.calls());
    }

    @Test
    void storageUnavailableShouldNotThrow() {
        ThrowingLevelExpService service = new ThrowingLevelExpService("sqlite");
        VanillaHookListener listener = new VanillaHookListener(plugin, service, baseConfig());
        PlayerMock player = server.addPlayer("safe");

        listener.onBlockBreak(new BlockBreakEvent(blockAtPlayer(player, Material.STONE), player));
        listener.onBlockBreak(new BlockBreakEvent(blockAtPlayer(player, Material.STONE), player));
    }

    @Test
    void storageUnavailableWarningShouldBeRateLimited() throws Exception {
        ThrowingLevelExpService service = new ThrowingLevelExpService("sqlite");
        VanillaHookListener listener = new VanillaHookListener(plugin, service, baseConfig());
        PlayerMock player = server.addPlayer("warn");

        listener.onBlockBreak(new BlockBreakEvent(blockAtPlayer(player, Material.STONE), player));
        long firstWarnAt = readLastStorageWarnAt(listener);
        assertTrue(firstWarnAt > 0L);

        listener.onBlockBreak(new BlockBreakEvent(blockAtPlayer(player, Material.STONE), player));
        long secondWarnAt = readLastStorageWarnAt(listener);
        assertEquals(firstWarnAt, secondWarnAt);
    }

    @Test
    void quitShouldCleanupPlayerRateState() {
        CapturingLevelExpService service = new CapturingLevelExpService();
        VanillaHookListener listener = new VanillaHookListener(plugin, service, configWithStrongCooldown());
        PlayerMock player = server.addPlayer("cooldown");
        Block block = blockAtPlayer(player, Material.STONE);

        listener.onBlockBreak(new BlockBreakEvent(block, player));
        listener.onBlockBreak(new BlockBreakEvent(block, player));
        assertEquals(1, service.calls());
        assertEquals(1, listener.activeStateCount());

        listener.onQuit(new PlayerQuitEvent(player, "quit"));
        listener.onBlockBreak(new BlockBreakEvent(block, player));

        assertEquals(2, service.calls());
        assertTrue(listener.activeStateCount() >= 1);
    }

    private long readLastStorageWarnAt(VanillaHookListener listener) throws Exception {
        Field field = VanillaHookListener.class.getDeclaredField("lastStorageWarnAt");
        field.setAccessible(true);
        AtomicLong value = (AtomicLong) field.get(listener);
        return value.get();
    }

    private Block blockAtPlayer(Player player, Material material) {
        Location location = player.getLocation();
        Block block = location.getBlock();
        block.setType(material);
        return block;
    }

    private org.bukkit.configuration.file.FileConfiguration baseConfig() {
        org.bukkit.configuration.file.YamlConfiguration config = new org.bukkit.configuration.file.YamlConfiguration();
        config.set("hooks.vanilla.enabled", true);
        config.set("hooks.vanilla.preset", "balanced");
        config.set("hooks.vanilla.anti_spam.enabled", true);
        config.set("hooks.vanilla.anti_spam.soft_cap_points_per_min", 120);
        config.set("hooks.vanilla.anti_spam.hard_cap_points_per_min", 180);
        config.set("hooks.vanilla.anti_spam.min_soft_multiplier", 0.25);
        config.set("hooks.vanilla.anti_spam.cleanup_interval_ticks", 1200);
        config.set("hooks.vanilla.anti_spam.player_state_ttl_seconds", 900);
        config.set("hooks.vanilla.anti_spam.ignored_game_modes", java.util.List.of("CREATIVE", "SPECTATOR"));
        config.set("hooks.vanilla.anti_spam.allowed_worlds", java.util.List.of());
        return config;
    }

    private org.bukkit.configuration.file.FileConfiguration configWithLowCaps() {
        org.bukkit.configuration.file.FileConfiguration config = baseConfig();
        config.set("hooks.vanilla.events.block_break.weight", 10);
        config.set("hooks.vanilla.events.block_break.cooldown_ms", 0);
        config.set("hooks.vanilla.events.block_break.bucket_capacity", 100);
        config.set("hooks.vanilla.events.block_break.bucket_refill_per_sec", 100);
        config.set("hooks.vanilla.events.block_break.bucket_cost", 1);
        config.set("hooks.vanilla.anti_spam.soft_cap_points_per_min", 10);
        config.set("hooks.vanilla.anti_spam.hard_cap_points_per_min", 15);
        return config;
    }

    private org.bukkit.configuration.file.FileConfiguration configWithStrongCooldown() {
        org.bukkit.configuration.file.FileConfiguration config = baseConfig();
        config.set("hooks.vanilla.events.block_break.weight", 5);
        config.set("hooks.vanilla.events.block_break.cooldown_ms", 60000);
        config.set("hooks.vanilla.events.block_break.bucket_capacity", 100);
        config.set("hooks.vanilla.events.block_break.bucket_refill_per_sec", 100);
        config.set("hooks.vanilla.events.block_break.bucket_cost", 1);
        return config;
    }

    private static class CapturingLevelExpService implements LevelExpService {
        private final Map<UUID, Long> pointsByPlayer = new ConcurrentHashMap<>();
        private final CopyOnWriteArrayList<Long> amounts = new CopyOnWriteArrayList<>();
        private final CopyOnWriteArrayList<String> reasons = new CopyOnWriteArrayList<>();

        @Override
        public LevelProfile getProfile(UUID playerId) {
            return LevelProfile.empty(playerId);
        }

        @Override
        public LevelProgressSnapshot addPoints(UUID playerId, long amount, String reason) {
            long current = pointsByPlayer.getOrDefault(playerId, 0L);
            long next = current + amount;
            pointsByPlayer.put(playerId, next);
            amounts.add(amount);
            reasons.add(reason);
            return new LevelProgressSnapshot(playerId, current, next, 1, 1, 0, 0, 0D, reason);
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

        int calls() {
            return amounts.size();
        }

        long lastAmount() {
            return amounts.isEmpty() ? 0L : amounts.get(amounts.size() - 1);
        }

        String lastReason() {
            return reasons.isEmpty() ? null : reasons.get(reasons.size() - 1);
        }

        CopyOnWriteArrayList<Long> amounts() {
            return amounts;
        }

        CopyOnWriteArrayList<String> reasons() {
            return reasons;
        }
    }

    private static class ThrowingLevelExpService extends CapturingLevelExpService {
        private final String backendId;

        private ThrowingLevelExpService(String backendId) {
            this.backendId = backendId;
        }

        @Override
        public LevelProgressSnapshot addPoints(UUID playerId, long amount, String reason) {
            throw new StorageUnavailableException(backendId, true, "forced");
        }
    }
}
