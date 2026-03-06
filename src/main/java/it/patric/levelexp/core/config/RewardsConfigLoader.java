package it.patric.levelexp.core.config;

import it.patric.levelexp.core.domain.RewardPolicyService;
import it.patric.levelexp.core.model.RewardDefinition;
import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public class RewardsConfigLoader {

    private final JavaPlugin plugin;

    public RewardsConfigLoader(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public RewardsConfig load() {
        ensureFileExists("rewards.yml");
        File file = new File(plugin.getDataFolder(), "rewards.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);

        RewardPolicyService.ReplayPolicy replayPolicy = parseReplayPolicy(yaml.getString("replay_policy", "one_time"));
        Map<Integer, RewardDefinition> rewardsByLevel = loadDefinitions(yaml.getConfigurationSection("rewards"));

        return new RewardsConfig(replayPolicy, rewardsByLevel);
    }

    private Map<Integer, RewardDefinition> loadDefinitions(ConfigurationSection section) {
        if (section == null) {
            return Map.of();
        }

        Map<Integer, RewardDefinition> out = new HashMap<>();
        for (String levelKey : section.getKeys(false)) {
            int level;
            try {
                level = Integer.parseInt(levelKey);
            } catch (NumberFormatException ex) {
                plugin.getLogger().warning("rewards.yml: invalid level key '" + levelKey + "', skipping.");
                continue;
            }

            if (level < 1) {
                plugin.getLogger().warning("rewards.yml: level must be >= 1, got " + level + ".");
                continue;
            }

            ConfigurationSection rewardSection = section.getConfigurationSection(levelKey);
            if (rewardSection == null) {
                plugin.getLogger().warning("rewards.yml: reward entry for level " + level + " must be a section.");
                continue;
            }

            List<String> commands = rewardSection.getStringList("commands").stream()
                    .map(String::trim)
                    .filter(value -> !value.isEmpty())
                    .collect(Collectors.toList());
            List<String> callbackKeys = rewardSection.getStringList("callbacks").stream()
                    .map(String::trim)
                    .filter(value -> !value.isEmpty())
                    .collect(Collectors.toList());

            out.put(level, new RewardDefinition(commands, callbackKeys));
        }
        return Map.copyOf(out);
    }

    private RewardPolicyService.ReplayPolicy parseReplayPolicy(String raw) {
        if (raw == null) {
            return RewardPolicyService.ReplayPolicy.ONE_TIME;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "always" -> RewardPolicyService.ReplayPolicy.ALWAYS;
            case "one_time", "onetime", "one-time" -> RewardPolicyService.ReplayPolicy.ONE_TIME;
            default -> {
                plugin.getLogger().warning("rewards.yml: invalid replay_policy '" + raw + "', using 'one_time'.");
                yield RewardPolicyService.ReplayPolicy.ONE_TIME;
            }
        };
    }

    private void ensureFileExists(String resourceName) {
        File file = new File(plugin.getDataFolder(), resourceName);
        if (!file.exists()) {
            plugin.saveResource(resourceName, false);
        }
    }

    public record RewardsConfig(
            RewardPolicyService.ReplayPolicy replayPolicy,
            Map<Integer, RewardDefinition> rewardsByLevel
    ) {
        public RewardsConfig {
            replayPolicy = replayPolicy == null ? RewardPolicyService.ReplayPolicy.ONE_TIME : replayPolicy;
            rewardsByLevel = rewardsByLevel == null ? Map.of() : Map.copyOf(rewardsByLevel);
        }
    }
}
