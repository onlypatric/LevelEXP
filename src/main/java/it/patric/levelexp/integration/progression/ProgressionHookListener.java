package it.patric.levelexp.integration.progression;

import io.papermc.paper.event.block.VaultChangeStateEvent;
import io.papermc.paper.event.player.PlayerTradeEvent;
import java.util.Locale;
import org.bukkit.Material;
import org.bukkit.block.Biome;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.FurnaceExtractEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.SmithItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerHarvestBlockEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.SmithingInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public class ProgressionHookListener implements Listener {

    private final JavaPlugin plugin;
    private final ProgressionSourceServiceImpl progressionService;
    private final MobClassifier mobClassifier;
    private BukkitTask playtimeTask;
    private BukkitTask cleanupTask;

    public ProgressionHookListener(
            JavaPlugin plugin,
            ProgressionSourceServiceImpl progressionService,
            MobClassifier mobClassifier
    ) {
        this.plugin = plugin;
        this.progressionService = progressionService;
        this.mobClassifier = mobClassifier;
    }

    public void start() {
        if (!plugin.isEnabled() || !progressionService.config().enabled()) {
            return;
        }
        if (playtimeTask == null) {
            playtimeTask = startPlaytimeTask();
        }
        if (cleanupTask == null) {
            cleanupTask = startCleanupTask();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreed(EntityBreedEvent event) {
        if (!(event.getBreeder() instanceof Player player)) {
            return;
        }
        if (mobClassifier.classify(event.getEntity().getType()) != MobClassifier.MobType.PASSIVE) {
            return;
        }
        progressionService.markActivity(player.getUniqueId());
        progressionService.award(player, "mob.passive_breed", event.getEntity().getType().name());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) {
            return;
        }

        MobClassifier.MobType mobType = mobClassifier.classify(event.getEntity().getType());
        String source = switch (mobType) {
            case BOSS -> "mob.boss_kill";
            case HOSTILE -> "mob.hostile_kill";
            case PASSIVE -> "mob.passive_kill";
            default -> "";
        };
        if (source.isBlank()) {
            return;
        }

        progressionService.markActivity(killer.getUniqueId());
        progressionService.award(killer, source, event.getEntity().getType().name());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        String material = event.getBlock().getType().name();
        if (!matchesMaterial("progress.mine_rare_ores", material)) {
            return;
        }
        progressionService.markActivity(player.getUniqueId());
        progressionService.award(player, "progress.mine_rare_ores", material);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHarvest(PlayerHarvestBlockEvent event) {
        Player player = event.getPlayer();
        String material = event.getHarvestedBlock().getType().name();
        if (!matchesMaterial("progress.harvest_or_fish", material)) {
            return;
        }
        progressionService.markActivity(player.getUniqueId());
        progressionService.award(player, "progress.harvest_or_fish", material);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH || event.getPlayer() == null) {
            return;
        }
        progressionService.markActivity(event.getPlayer().getUniqueId());
        progressionService.award(event.getPlayer(), "progress.harvest_or_fish", "caught_fish");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSmith(SmithItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        SmithingInventory inventory = event.getInventory();
        if (!isNetheriteUpgrade(inventory)) {
            return;
        }
        progressionService.markActivity(player.getUniqueId());
        progressionService.award(player, "progress.netherite_upgrade", "diamond_to_netherite");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent event) {
        Player player = event.getEnchanter();
        progressionService.markActivity(player.getUniqueId());
        progressionService.award(player, "progress.enchant_table_use", "enchant_table");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAnvil(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!(event.getView().getTopInventory() instanceof AnvilInventory)) {
            return;
        }
        if (event.getRawSlot() != 2) {
            return;
        }
        ItemStack current = event.getCurrentItem();
        if (current == null || current.getType() == Material.AIR) {
            return;
        }
        progressionService.markActivity(player.getUniqueId());
        progressionService.award(player, "progress.anvil_use", current.getType().name());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTrade(PlayerTradeEvent event) {
        Player player = event.getPlayer();
        progressionService.markActivity(player.getUniqueId());
        progressionService.award(player, "survival.villager_trade", event.getVillager().getType().name());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVaultState(VaultChangeStateEvent event) {
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        if (!event.getNewState().name().equalsIgnoreCase("EJECTING")) {
            return;
        }
        progressionService.markActivity(player.getUniqueId());
        progressionService.award(player, "survival.trial_vault_open", event.getNewState().name());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.getFrom() == null || event.getTo() == null) {
            return;
        }
        if (event.getFrom().distanceSquared(event.getTo()) >= 0.25D) {
            progressionService.markActivity(event.getPlayer().getUniqueId());
        }

        Biome fromBiome = event.getFrom().getBlock().getBiome();
        Biome toBiome = event.getTo().getBlock().getBiome();
        if (fromBiome == toBiome) {
            return;
        }

        String biomeKey = toBiome.name();
        if (progressionService.rememberBiomeAndDetectChange(event.getPlayer().getUniqueId(), biomeKey)) {
            progressionService.award(event.getPlayer(), ProgressionConfigModel.SOURCE_NEW_BIOME, biomeKey);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        progressionService.markActivity(event.getPlayer().getUniqueId());
        progressionService.rememberBiomeAndDetectChange(event.getPlayer().getUniqueId(), event.getPlayer().getLocation().getBlock().getBiome().name());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        if (event.getPlayer() != null) {
            progressionService.removePlayerState(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSmelt(FurnaceExtractEvent event) {
        if (event.getPlayer() == null) {
            return;
        }
        progressionService.markActivity(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (event.getWhoClicked() instanceof Player player) {
            progressionService.markActivity(player.getUniqueId());
        }
    }

    private BukkitTask startPlaytimeTask() {
        return plugin.getServer().getScheduler().runTaskTimer(
                plugin,
                () -> {
                    for (Player player : plugin.getServer().getOnlinePlayers()) {
                        if (progressionService.shouldAwardPlaytime(player.getUniqueId())) {
                            progressionService.award(player, ProgressionConfigModel.SOURCE_PLAYTIME, "active_playtime");
                            progressionService.markPlaytimeAwarded(player.getUniqueId());
                        }
                    }
                },
                20L * 30L,
                20L * 30L
        );
    }

    private BukkitTask startCleanupTask() {
        long ticks = progressionService.config().global().antiSpam().cleanupIntervalTicks();
        return plugin.getServer().getScheduler().runTaskTimer(
                plugin,
                progressionService::cleanupStates,
                ticks,
                ticks
        );
    }

    private boolean matchesMaterial(String sourceKey, String materialName) {
        ProgressionConfigModel.SourceSettings source = progressionService.config().source(sourceKey);
        if (source == null || !source.enabled()) {
            return false;
        }
        return source.matchesMaterial(materialName == null ? "" : materialName.toLowerCase(Locale.ROOT));
    }

    private boolean isNetheriteUpgrade(SmithingInventory inventory) {
        if (inventory == null) {
            return false;
        }
        ItemStack equipment = inventory.getInputEquipment();
        ItemStack mineral = inventory.getInputMineral();
        ItemStack result = inventory.getResult();
        if (equipment == null || mineral == null || result == null) {
            return false;
        }

        String equipmentType = equipment.getType().name();
        String resultType = result.getType().name();
        if (!equipmentType.startsWith("DIAMOND_")) {
            return false;
        }
        if (!resultType.startsWith("NETHERITE_")) {
            return false;
        }
        return mineral.getType() == Material.NETHERITE_INGOT;
    }

    public void stop() {
        if (playtimeTask != null) {
            playtimeTask.cancel();
            playtimeTask = null;
        }
        if (cleanupTask != null) {
            cleanupTask.cancel();
            cleanupTask = null;
        }
    }
}
