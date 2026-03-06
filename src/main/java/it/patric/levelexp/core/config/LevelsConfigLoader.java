package it.patric.levelexp.core.config;

import java.io.File;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public class LevelsConfigLoader {

    private final JavaPlugin plugin;

    public LevelsConfigLoader(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public Map<Integer, Long> loadValidatedOverrides(LevelCurveCalculator formulaCalculator) {
        ensureFileExists("levels.yml");
        File file = new File(plugin.getDataFolder(), "levels.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);

        ConfigurationSection section = yaml.getConfigurationSection("levels");
        if (section == null) {
            return Map.of();
        }

        Map<Integer, Long> rawOverrides = new TreeMap<>();
        for (String key : section.getKeys(false)) {
            int level;
            try {
                level = Integer.parseInt(key);
            } catch (NumberFormatException ex) {
                plugin.getLogger().warning("levels.yml: invalid level key '" + key + "', skipping.");
                continue;
            }

            if (level < 2) {
                plugin.getLogger().warning("levels.yml: level override must be >= 2, got " + level + ".");
                continue;
            }

            Object rawValue = section.get(key);
            if (!(rawValue instanceof Number number)) {
                plugin.getLogger().warning("levels.yml: override for level " + level + " is not numeric, skipping.");
                continue;
            }

            long threshold = number.longValue();
            if (threshold <= 0L) {
                plugin.getLogger().warning("levels.yml: override for level " + level + " must be > 0, skipping.");
                continue;
            }
            rawOverrides.put(level, threshold);
        }

        if (rawOverrides.isEmpty()) {
            return Map.of();
        }

        int highestLevel = rawOverrides.keySet().stream().max(Integer::compareTo).orElse(1);
        long previousThreshold = 0L;
        Map<Integer, Long> validOverrides = new HashMap<>();

        for (int level = 2; level <= highestLevel; level++) {
            long defaultAdvance = formulaCalculator.defaultPointsRequiredToAdvanceFrom(level - 1);
            long defaultThreshold = safeAdd(previousThreshold, defaultAdvance);
            Long overrideThreshold = rawOverrides.get(level);

            if (overrideThreshold == null) {
                previousThreshold = defaultThreshold;
                continue;
            }

            if (overrideThreshold <= previousThreshold) {
                plugin.getLogger().warning(
                        "levels.yml: override level " + level + " (" + overrideThreshold + ") is not strictly greater than level "
                                + (level - 1) + " threshold (" + previousThreshold + "), using formula fallback."
                );
                previousThreshold = defaultThreshold;
                continue;
            }

            validOverrides.put(level, overrideThreshold);
            previousThreshold = overrideThreshold;
        }

        plugin.getLogger().info(
                "Loaded " + validOverrides.size() + " level overrides from levels.yml (locale="
                        + Locale.getDefault() + ")."
        );
        return Map.copyOf(validOverrides);
    }

    private long safeAdd(long left, long right) {
        if (Long.MAX_VALUE - left < right) {
            return Long.MAX_VALUE;
        }
        return left + right;
    }

    private void ensureFileExists(String resourceName) {
        File file = new File(plugin.getDataFolder(), resourceName);
        if (!file.exists()) {
            plugin.saveResource(resourceName, false);
        }
    }
}
