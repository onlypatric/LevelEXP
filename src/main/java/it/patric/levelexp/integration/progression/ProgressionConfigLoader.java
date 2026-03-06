package it.patric.levelexp.integration.progression;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public class ProgressionConfigLoader {

    private static final String ROOT = "progression";

    private final JavaPlugin plugin;
    private final Logger logger;

    public ProgressionConfigLoader(JavaPlugin plugin) {
        this.plugin = plugin;
        this.logger = plugin.getLogger();
    }

    ProgressionConfigLoader(Logger logger) {
        this.plugin = null;
        this.logger = logger;
    }

    public ProgressionConfigModel load() {
        if (plugin == null) {
            return ProgressionConfigModel.disabled();
        }
        File file = new File(plugin.getDataFolder(), "progression.yml");
        if (!file.exists()) {
            warn("progression.yml missing. Progression sources disabled.");
            return ProgressionConfigModel.disabled();
        }

        FileConfiguration config = YamlConfiguration.loadConfiguration(file);
        return parse(config);
    }

    ProgressionConfigModel parse(FileConfiguration config) {
        try {
            boolean enabled = config.getBoolean(ROOT + ".enabled", true);
            String activePreset = normalize(config.getString(ROOT + ".active_preset", "grind_slow"));
            String presetBase = ROOT + ".presets." + activePreset;

            ConfigurationSection presetSection = config.getConfigurationSection(presetBase);
            if (presetSection == null) {
                warn("Missing progression preset '" + activePreset + "'. Progression disabled.");
                return ProgressionConfigModel.disabled();
            }

            ProgressionConfigModel.GlobalSettings global = parseGlobal(config, presetBase + ".global");
            Map<String, ProgressionConfigModel.SourceSettings> sources = parseSources(config, presetBase + ".sources");
            if (sources.isEmpty()) {
                warn("Preset '" + activePreset + "' has no valid sources. Progression disabled.");
                return ProgressionConfigModel.disabled();
            }
            ProgressionConfigModel.MobClassification classification = parseMobClassification(config);

            return new ProgressionConfigModel(enabled, activePreset, global, sources, classification);
        } catch (RuntimeException ex) {
            warn("Invalid progression.yml: " + ex.getMessage() + ". Progression disabled.");
            return ProgressionConfigModel.disabled();
        }
    }

    private ProgressionConfigModel.GlobalSettings parseGlobal(FileConfiguration config, String path) {
        double globalMultiplier = readDouble(config, path + ".global_multiplier", 0.35D, 0.001D, 100D);
        long playtimeIntervalSeconds = readLong(config, path + ".playtime.interval_seconds", 300L, 60L, 86_400L);
        long activeWindowSeconds = readLong(config, path + ".playtime.active_window_seconds", 90L, 5L, 86_400L);

        ProgressionConfigModel.AntiSpamSettings antiSpam = new ProgressionConfigModel.AntiSpamSettings(
                config.getBoolean(path + ".anti_spam.enabled", true),
                readLong(config, path + ".anti_spam.soft_cap_points_per_min", 40L, 0L, Long.MAX_VALUE),
                readLong(config, path + ".anti_spam.hard_cap_points_per_min", 60L, 0L, Long.MAX_VALUE),
                readDouble(config, path + ".anti_spam.min_soft_multiplier", 0.20D, 0D, 1D),
                readLong(config, path + ".anti_spam.cleanup_interval_ticks", 6000L, 20L, Long.MAX_VALUE),
                readLong(config, path + ".anti_spam.player_state_ttl_seconds", 900L, 30L, Long.MAX_VALUE),
                parseUpperSet(config.getStringList(path + ".anti_spam.ignored_game_modes"), Set.of("CREATIVE", "SPECTATOR")),
                parseLowerSet(config.getStringList(path + ".anti_spam.allowed_worlds"))
        );
        return new ProgressionConfigModel.GlobalSettings(globalMultiplier, antiSpam, playtimeIntervalSeconds, activeWindowSeconds);
    }

    private Map<String, ProgressionConfigModel.SourceSettings> parseSources(FileConfiguration config, String path) {
        ConfigurationSection section = config.getConfigurationSection(path);
        if (section == null) {
            return Map.of();
        }

        Map<String, ProgressionConfigModel.SourceSettings> out = new LinkedHashMap<>();
        collectSourceSettings(section, "", out);
        return Map.copyOf(out);
    }

    private void collectSourceSettings(
            ConfigurationSection parent,
            String prefix,
            Map<String, ProgressionConfigModel.SourceSettings> out
    ) {
        for (String rawKey : parent.getKeys(false)) {
            ConfigurationSection child = parent.getConfigurationSection(rawKey);
            if (child == null) {
                continue;
            }
            String composedKey = prefix.isBlank() ? rawKey : prefix + "." + rawKey;
            if (looksLikeSourceSettings(child)) {
                out.put(normalize(composedKey), parseSourceSettings(child, composedKey));
                continue;
            }
            collectSourceSettings(child, composedKey, out);
        }
    }

    private ProgressionConfigModel.SourceSettings parseSourceSettings(ConfigurationSection section, String sourceKey) {
        String basePath = ROOT + ".presets.<active>.sources." + sourceKey;
        return new ProgressionConfigModel.SourceSettings(
                section.getBoolean("enabled", true),
                readLong(section, "base_points", 1L, 0L, Long.MAX_VALUE, basePath),
                (int) readLong(section, "backoff_start_level", 0L, 0L, 10_000L, basePath),
                (int) readLong(section, "hard_cap_level", 0L, 0L, 10_000L, basePath),
                readLong(section, "cooldown_ms", 0L, 0L, Long.MAX_VALUE, basePath),
                readDouble(section, "bucket_capacity", 5D, 0.0001D, 1_000_000D, basePath),
                readDouble(section, "bucket_refill_per_sec", 1D, 0D, 1_000_000D, basePath),
                readDouble(section, "bucket_cost", 1D, 0.0001D, 1_000_000D, basePath),
                normalize(section.getString("subtype_mode", "dynamic")),
                section.getString("fixed_subtype", ""),
                parseFilters(section.getConfigurationSection("filters")),
                section.getBoolean("apply_anti_spam", true),
                section.getBoolean("one_shot", false)
        );
    }

    private boolean looksLikeSourceSettings(ConfigurationSection section) {
        return section.contains("base_points")
                || section.contains("hard_cap_level")
                || section.contains("bucket_capacity")
                || section.contains("subtype_mode")
                || section.contains("one_shot");
    }

    private ProgressionConfigModel.SourceFilters parseFilters(ConfigurationSection section) {
        if (section == null) {
            return ProgressionConfigModel.SourceFilters.empty();
        }
        return new ProgressionConfigModel.SourceFilters(
                parseLowerSet(section.getStringList("materials")),
                parseUpperSet(section.getStringList("entities"), Set.of()),
                parseUpperSet(section.getStringList("states"), Set.of())
        );
    }

    private ProgressionConfigModel.MobClassification parseMobClassification(FileConfiguration config) {
        String base = ROOT + ".mob_classification";
        return new ProgressionConfigModel.MobClassification(
                parseUpperSet(config.getStringList(base + ".passive.include"), Set.of()),
                parseUpperSet(config.getStringList(base + ".passive.exclude"), Set.of()),
                parseUpperSet(config.getStringList(base + ".hostile.include"), Set.of()),
                parseUpperSet(config.getStringList(base + ".hostile.exclude"), Set.of()),
                parseUpperSet(config.getStringList(base + ".boss.include"), Set.of("WITHER", "ENDER_DRAGON", "WARDEN")),
                parseUpperSet(config.getStringList(base + ".boss.exclude"), Set.of())
        );
    }

    private Set<String> parseUpperSet(List<String> raw, Set<String> fallback) {
        if (raw == null || raw.isEmpty()) {
            return fallback;
        }
        Set<String> parsed = raw.stream()
                .filter(item -> item != null && !item.isBlank())
                .map(item -> item.trim().toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());
        return parsed.isEmpty() ? fallback : parsed;
    }

    private Set<String> parseLowerSet(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return Set.of();
        }
        return raw.stream()
                .filter(item -> item != null && !item.isBlank())
                .map(item -> item.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    private long readLong(FileConfiguration config, String path, long fallback, long min, long max) {
        long value = config.getLong(path, fallback);
        if (value < min || value > max) {
            warn("Invalid long '" + path + "'=" + value + ", fallback=" + fallback);
            return fallback;
        }
        return value;
    }

    private long readLong(ConfigurationSection section, String key, long fallback, long min, long max, String contextPath) {
        long value = section.getLong(key, fallback);
        if (value < min || value > max) {
            warn("Invalid long '" + contextPath + "." + key + "'=" + value + ", fallback=" + fallback);
            return fallback;
        }
        return value;
    }

    private double readDouble(FileConfiguration config, String path, double fallback, double min, double max) {
        double value = config.getDouble(path, fallback);
        if (Double.isNaN(value) || value < min || value > max) {
            warn("Invalid double '" + path + "'=" + value + ", fallback=" + fallback);
            return fallback;
        }
        return value;
    }

    private double readDouble(
            ConfigurationSection section,
            String key,
            double fallback,
            double min,
            double max,
            String contextPath
    ) {
        double value = section.getDouble(key, fallback);
        if (Double.isNaN(value) || value < min || value > max) {
            warn("Invalid double '" + contextPath + "." + key + "'=" + value + ", fallback=" + fallback);
            return fallback;
        }
        return value;
    }

    private String normalize(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private void warn(String message) {
        logger.warning("[LevelEXP][progression] " + message);
    }
}
