package it.patric.levelexp.integration.uaa;

import it.patric.levelexp.api.event.LevelUpEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class LevelAdvancementListener implements Listener {

    private final JavaPlugin plugin;
    private final UltimateAdvancementBridge bridge;

    public LevelAdvancementListener(JavaPlugin plugin, UltimateAdvancementBridge bridge) {
        this.plugin = plugin;
        this.bridge = bridge;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLevelUp(LevelUpEvent event) {
        bridge.onLevelUp(event.snapshot());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (!bridge.isRetroSyncEnabled()) {
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> bridge.retroSync(event.getPlayer()));
    }
}
