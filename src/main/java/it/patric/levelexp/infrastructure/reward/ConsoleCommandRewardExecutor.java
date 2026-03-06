package it.patric.levelexp.infrastructure.reward;

import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class ConsoleCommandRewardExecutor {

    private final JavaPlugin plugin;

    public ConsoleCommandRewardExecutor(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void execute(Player player, int level, List<String> commands) {
        if (player == null || commands == null || commands.isEmpty()) {
            return;
        }
        for (String raw : commands) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String command = raw
                    .replace("{player}", player.getName())
                    .replace("{level}", String.valueOf(level));
            try {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning(
                        "Reward command failed for player=" + player.getName() + " level=" + level + " command='" + command + "': "
                                + ex.getMessage()
                );
            }
        }
        plugin.getLogger().fine("Reward commands executed for " + player.getName() + " at level " + level);
    }
}
