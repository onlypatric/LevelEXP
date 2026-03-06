package it.patric.levelexp.integration.vanilla;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public record VanillaHookConfigModel(
        boolean enabled,
        String preset,
        AntiSpamSettings antiSpam,
        Map<String, EventSettings> events
) {

    public static final Set<String> EVENT_KEYS = Set.of("kill", "block_break", "fishing", "smelting", "crafting");

    public VanillaHookConfigModel {
        preset = Objects.requireNonNull(preset, "preset");
        antiSpam = Objects.requireNonNull(antiSpam, "antiSpam");
        events = Map.copyOf(Objects.requireNonNull(events, "events"));
    }

    public EventSettings event(String key) {
        if (key == null) {
            return null;
        }
        return events.get(key.toLowerCase(Locale.ROOT));
    }

    public record EventSettings(
            boolean enabled,
            long weight,
            long cooldownMs,
            double bucketCapacity,
            double bucketRefillPerSec,
            double bucketCost
    ) {
    }

    public record AntiSpamSettings(
            boolean enabled,
            long softCapPointsPerMin,
            long hardCapPointsPerMin,
            double minSoftMultiplier,
            long cleanupIntervalTicks,
            long playerStateTtlSeconds,
            Set<String> ignoredGameModes,
            Set<String> allowedWorlds
    ) {
        public AntiSpamSettings {
            ignoredGameModes = Set.copyOf(Objects.requireNonNull(ignoredGameModes, "ignoredGameModes"));
            allowedWorlds = Set.copyOf(Objects.requireNonNull(allowedWorlds, "allowedWorlds"));
        }

        public boolean isIgnoredGameMode(String gameMode) {
            if (gameMode == null || gameMode.isBlank()) {
                return false;
            }
            return ignoredGameModes.contains(gameMode.trim().toUpperCase(Locale.ROOT));
        }

        public boolean isWorldAllowed(String worldName) {
            if (allowedWorlds.isEmpty()) {
                return true;
            }
            if (worldName == null || worldName.isBlank()) {
                return false;
            }
            return allowedWorlds.contains(worldName.trim().toLowerCase(Locale.ROOT));
        }
    }
}
