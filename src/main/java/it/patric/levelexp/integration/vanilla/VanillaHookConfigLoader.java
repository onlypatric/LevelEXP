package it.patric.levelexp.integration.vanilla;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.bukkit.configuration.file.FileConfiguration;

public class VanillaHookConfigLoader {

    private static final String BASE = "hooks.vanilla";
    private static final Set<String> DEFAULT_IGNORED_GAME_MODES = Set.of("CREATIVE", "SPECTATOR");

    private final Logger logger;

    public VanillaHookConfigLoader(Logger logger) {
        this.logger = logger;
    }

    public VanillaHookConfigModel load(FileConfiguration config) {
        boolean enabled = config.getBoolean(BASE + ".enabled", true);
        String preset = parsePreset(config.getString(BASE + ".preset", "balanced"));

        VanillaHookConfigModel.AntiSpamSettings antiSpam = parseAntiSpam(config);
        Map<String, VanillaHookConfigModel.EventSettings> events = parseEvents(config, preset);

        return new VanillaHookConfigModel(enabled, preset, antiSpam, events);
    }

    private Map<String, VanillaHookConfigModel.EventSettings> parseEvents(FileConfiguration config, String preset) {
        Map<String, VanillaHookConfigModel.EventSettings> out = new LinkedHashMap<>();
        for (String key : VanillaHookConfigModel.EVENT_KEYS) {
            out.put(key, parseEvent(config, key, preset));
        }
        return out;
    }

    private VanillaHookConfigModel.EventSettings parseEvent(FileConfiguration config, String key, String preset) {
        String eventBase = BASE + ".events." + key;

        long presetWeight = presetWeight(key, preset);
        long fallbackWeight = balancedWeight(key);
        long defaultWeight = presetWeight >= 0L ? presetWeight : fallbackWeight;

        boolean enabled = config.getBoolean(eventBase + ".enabled", true);
        long weight = readLong(config, eventBase + ".weight", defaultWeight, 0L, Long.MAX_VALUE);
        long cooldownMs = readLong(config, eventBase + ".cooldown_ms", defaultCooldownMs(key), 0L, Long.MAX_VALUE);
        double bucketCapacity = readDouble(config, eventBase + ".bucket_capacity", defaultBucketCapacity(key), 0.0001D, 10000D);
        double bucketRefillPerSec = readDouble(config, eventBase + ".bucket_refill_per_sec", defaultBucketRefillPerSec(key), 0D, 10000D);
        double bucketCost = readDouble(config, eventBase + ".bucket_cost", 1D, 0.0001D, 10000D);

        return new VanillaHookConfigModel.EventSettings(
                enabled,
                weight,
                cooldownMs,
                bucketCapacity,
                bucketRefillPerSec,
                bucketCost
        );
    }

    private VanillaHookConfigModel.AntiSpamSettings parseAntiSpam(FileConfiguration config) {
        String antiSpamBase = BASE + ".anti_spam";

        boolean enabled = config.getBoolean(antiSpamBase + ".enabled", true);
        long softCap = readLong(config, antiSpamBase + ".soft_cap_points_per_min", 120L, 0L, Long.MAX_VALUE);
        long hardCap = readLong(config, antiSpamBase + ".hard_cap_points_per_min", 180L, 0L, Long.MAX_VALUE);
        if (hardCap < softCap) {
            warn("Invalid anti-spam cap configuration (hard < soft). Falling back to defaults 120/180.");
            softCap = 120L;
            hardCap = 180L;
        }

        double minSoftMultiplier = readDouble(config, antiSpamBase + ".min_soft_multiplier", 0.25D, 0D, 1D);
        long cleanupIntervalTicks = readLong(config, antiSpamBase + ".cleanup_interval_ticks", 6000L, 1L, Long.MAX_VALUE);
        long stateTtlSeconds = readLong(config, antiSpamBase + ".player_state_ttl_seconds", 900L, 1L, Long.MAX_VALUE);

        Set<String> ignoredGameModes = parseUppercaseSet(
                config.getStringList(antiSpamBase + ".ignored_game_modes"),
                DEFAULT_IGNORED_GAME_MODES
        );
        Set<String> allowedWorlds = parseLowercaseSet(config.getStringList(antiSpamBase + ".allowed_worlds"));

        return new VanillaHookConfigModel.AntiSpamSettings(
                enabled,
                softCap,
                hardCap,
                minSoftMultiplier,
                cleanupIntervalTicks,
                stateTtlSeconds,
                ignoredGameModes,
                allowedWorlds
        );
    }

    private String parsePreset(String rawPreset) {
        if (rawPreset == null || rawPreset.isBlank()) {
            return "balanced";
        }
        String normalized = rawPreset.trim().toLowerCase(Locale.ROOT);
        if (!Set.of("casual", "balanced", "grind").contains(normalized)) {
            warn("Invalid vanilla hook preset '" + rawPreset + "', using 'balanced'.");
            return "balanced";
        }
        return normalized;
    }

    private long presetWeight(String key, String preset) {
        long base = balancedWeight(key);
        return switch (preset) {
            case "casual" -> Math.max(0L, Math.round(base * 0.7D));
            case "grind" -> Math.max(0L, Math.round(base * 1.4D));
            default -> base;
        };
    }

    private long balancedWeight(String key) {
        return switch (key) {
            case "kill" -> 10L;
            case "block_break" -> 2L;
            case "fishing" -> 5L;
            case "smelting" -> 4L;
            case "crafting" -> 3L;
            default -> 1L;
        };
    }

    private long defaultCooldownMs(String key) {
        return switch (key) {
            case "kill" -> 1500L;
            case "block_break" -> 250L;
            case "fishing" -> 5000L;
            case "smelting" -> 700L;
            case "crafting" -> 900L;
            default -> 1000L;
        };
    }

    private double defaultBucketCapacity(String key) {
        return switch (key) {
            case "kill" -> 6D;
            case "block_break" -> 12D;
            case "fishing" -> 4D;
            case "smelting" -> 8D;
            case "crafting" -> 7D;
            default -> 5D;
        };
    }

    private double defaultBucketRefillPerSec(String key) {
        return switch (key) {
            case "kill" -> 0.7D;
            case "block_break" -> 4D;
            case "fishing" -> 0.3D;
            case "smelting" -> 1.5D;
            case "crafting" -> 1D;
            default -> 1D;
        };
    }

    private long readLong(FileConfiguration config, String path, long fallback, long min, long max) {
        long value = config.getLong(path, fallback);
        if (value < min || value > max) {
            warn("Invalid long value for '" + path + "': " + value + " (allowed " + min + ".." + max + "). Using " + fallback);
            return fallback;
        }
        return value;
    }

    private double readDouble(FileConfiguration config, String path, double fallback, double min, double max) {
        double value = config.getDouble(path, fallback);
        if (Double.isNaN(value) || value < min || value > max) {
            warn("Invalid double value for '" + path + "': " + value + " (allowed " + min + ".." + max + "). Using " + fallback);
            return fallback;
        }
        return value;
    }

    private Set<String> parseUppercaseSet(List<String> rawValues, Set<String> fallback) {
        Set<String> parsed = rawValues == null
                ? Set.of()
                : rawValues.stream()
                        .filter(value -> value != null && !value.isBlank())
                        .map(value -> value.trim().toUpperCase(Locale.ROOT))
                        .collect(Collectors.toSet());
        if (parsed.isEmpty()) {
            return fallback;
        }
        return parsed;
    }

    private Set<String> parseLowercaseSet(List<String> rawValues) {
        if (rawValues == null) {
            return Set.of();
        }
        return rawValues.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(value -> value.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    private void warn(String message) {
        if (logger != null) {
            logger.warning("[LevelEXP][vanilla-hooks] " + message);
        }
    }
}
