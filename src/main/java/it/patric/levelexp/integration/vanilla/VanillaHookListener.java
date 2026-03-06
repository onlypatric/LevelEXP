package it.patric.levelexp.integration.vanilla;

import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.infrastructure.storage.StorageUnavailableException;
import java.util.concurrent.atomic.AtomicLong;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.FurnaceExtractEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public class VanillaHookListener implements Listener {

    private final JavaPlugin plugin;
    private final LevelExpService levelExpService;
    private final VanillaHookConfigModel config;
    private final HookRateLimiterRegistry limiterRegistry;
    private final VanillaHookPolicyEngine policyEngine;
    private final AtomicLong lastStorageWarnAt = new AtomicLong(0L);
    private final BukkitTask cleanupTask;

    public VanillaHookListener(JavaPlugin plugin, LevelExpService levelExpService, FileConfiguration config) {
        this.plugin = plugin;
        this.levelExpService = levelExpService;
        this.config = new VanillaHookConfigLoader(plugin.getLogger()).load(config);
        this.limiterRegistry = new HookRateLimiterRegistry();
        this.policyEngine = new VanillaHookPolicyEngine(this.config, limiterRegistry, new VanillaReasonBuilder());
        this.cleanupTask = startCleanupTask();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) {
            return;
        }
        applyPolicy(killer, "kill", event.getEntity().getType().name());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        applyPolicy(event.getPlayer(), "block_break", event.getBlock().getType().name());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH || event.getPlayer() == null) {
            return;
        }
        applyPolicy(event.getPlayer(), "fishing", "caught_fish");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSmeltExtract(FurnaceExtractEvent event) {
        applyPolicy(event.getPlayer(), "smelting", event.getItemType().name());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        String subtype = "unknown";
        if (event.getRecipe() != null && event.getRecipe().getResult() != null && event.getRecipe().getResult().getType() != null) {
            subtype = event.getRecipe().getResult().getType().name();
        }
        applyPolicy(player, "crafting", subtype);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onQuit(PlayerQuitEvent event) {
        if (event.getPlayer() != null) {
            limiterRegistry.remove(event.getPlayer().getUniqueId());
        }
    }

    private void applyPolicy(Player player, String eventKey, String subtype) {
        VanillaHookPolicyEngine.HookDecision decision = policyEngine.evaluate(
                new VanillaHookPolicyEngine.PlayerContext(
                        player.getUniqueId(),
                        player.getWorld() == null ? null : player.getWorld().getName(),
                        player.getGameMode() == null ? null : player.getGameMode().name()
                ),
                eventKey,
                subtype
        );
        if (!decision.accepted() || decision.awardedPoints() <= 0L) {
            return;
        }

        try {
            levelExpService.addPoints(player.getUniqueId(), decision.awardedPoints(), decision.reason());
        } catch (StorageUnavailableException ex) {
            long now = System.currentTimeMillis();
            long last = lastStorageWarnAt.get();
            if (now - last < 10_000L || !lastStorageWarnAt.compareAndSet(last, now)) {
                return;
            }
            plugin.getLogger().warning("Vanilla hook skipped because storage is unavailable: backend=" + ex.backendId());
        }
    }

    private BukkitTask startCleanupTask() {
        if (!config.antiSpam().enabled()) {
            return null;
        }
        long ticks = Math.max(20L, config.antiSpam().cleanupIntervalTicks());
        return plugin.getServer().getScheduler().runTaskTimer(
                plugin,
                () -> limiterRegistry.cleanupExpired(System.currentTimeMillis(), config.antiSpam().playerStateTtlSeconds()),
                ticks,
                ticks
        );
    }

    int activeStateCount() {
        return limiterRegistry.size();
    }

    public void stop() {
        if (cleanupTask != null) {
            cleanupTask.cancel();
        }
    }
}
