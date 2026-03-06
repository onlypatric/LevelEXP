package it.patric.levelexp.integration.progression;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public record ProgressionConfigModel(
        boolean enabled,
        String activePreset,
        GlobalSettings global,
        Map<String, SourceSettings> sources,
        MobClassification mobClassification
) {

    public static final String SOURCE_NEW_BIOME = "progress.new_biome";
    public static final String SOURCE_PLAYTIME = "progress.playtime_active";

    public ProgressionConfigModel {
        activePreset = activePreset == null || activePreset.isBlank() ? "grind_slow" : activePreset.trim().toLowerCase(Locale.ROOT);
        global = Objects.requireNonNull(global, "global");
        sources = Map.copyOf(Objects.requireNonNull(sources, "sources"));
        mobClassification = Objects.requireNonNull(mobClassification, "mobClassification");
    }

    public SourceSettings source(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        return sources.get(key.trim().toLowerCase(Locale.ROOT));
    }

    public static ProgressionConfigModel disabled() {
        return new ProgressionConfigModel(
                false,
                "grind_slow",
                GlobalSettings.defaults(),
                Map.of(),
                MobClassification.defaults()
        );
    }

    public record GlobalSettings(
            double globalMultiplier,
            AntiSpamSettings antiSpam,
            long playtimeIntervalSeconds,
            long playtimeActiveWindowSeconds
    ) {
        public GlobalSettings {
            antiSpam = Objects.requireNonNull(antiSpam, "antiSpam");
            playtimeIntervalSeconds = Math.max(60L, playtimeIntervalSeconds);
            playtimeActiveWindowSeconds = Math.max(5L, playtimeActiveWindowSeconds);
            globalMultiplier = Math.max(0.001D, globalMultiplier);
        }

        public static GlobalSettings defaults() {
            return new GlobalSettings(0.35D, AntiSpamSettings.defaults(), 300L, 90L);
        }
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
            softCapPointsPerMin = Math.max(0L, softCapPointsPerMin);
            hardCapPointsPerMin = Math.max(softCapPointsPerMin, hardCapPointsPerMin);
            minSoftMultiplier = Math.max(0D, Math.min(1D, minSoftMultiplier));
            cleanupIntervalTicks = Math.max(20L, cleanupIntervalTicks);
            playerStateTtlSeconds = Math.max(30L, playerStateTtlSeconds);
            ignoredGameModes = normalizeUpper(ignoredGameModes);
            allowedWorlds = normalizeLower(allowedWorlds);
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

        public static AntiSpamSettings defaults() {
            return new AntiSpamSettings(
                    true,
                    40L,
                    60L,
                    0.20D,
                    6000L,
                    900L,
                    Set.of("CREATIVE", "SPECTATOR"),
                    Set.of()
            );
        }
    }

    public record SourceSettings(
            boolean enabled,
            long basePoints,
            int backoffStartLevel,
            int hardCapLevel,
            long cooldownMs,
            double bucketCapacity,
            double bucketRefillPerSec,
            double bucketCost,
            String subtypeMode,
            String fixedSubtype,
            SourceFilters filters,
            boolean applyAntiSpam,
            boolean oneShot
    ) {
        public SourceSettings {
            basePoints = Math.max(0L, basePoints);
            backoffStartLevel = Math.max(0, backoffStartLevel);
            hardCapLevel = Math.max(0, hardCapLevel);
            cooldownMs = Math.max(0L, cooldownMs);
            bucketCapacity = Math.max(0.0001D, bucketCapacity);
            bucketRefillPerSec = Math.max(0D, bucketRefillPerSec);
            bucketCost = Math.max(0.0001D, bucketCost);
            subtypeMode = subtypeMode == null || subtypeMode.isBlank() ? "dynamic" : subtypeMode.trim().toLowerCase(Locale.ROOT);
            fixedSubtype = fixedSubtype == null ? "" : fixedSubtype.trim();
            filters = filters == null ? SourceFilters.empty() : filters;
        }

        public boolean matchesMaterial(String materialName) {
            return filters.matchesMaterial(materialName);
        }

        public boolean matchesEntity(String entityName) {
            return filters.matchesEntity(entityName);
        }

        public boolean matchesState(String stateName) {
            return filters.matchesState(stateName);
        }
    }

    public record SourceFilters(
            Set<String> materials,
            Set<String> entities,
            Set<String> states
    ) {
        public SourceFilters {
            materials = normalizeLower(materials);
            entities = normalizeUpper(entities);
            states = normalizeUpper(states);
        }

        public static SourceFilters empty() {
            return new SourceFilters(Set.of(), Set.of(), Set.of());
        }

        public boolean matchesMaterial(String materialName) {
            if (materials.isEmpty()) {
                return true;
            }
            if (materialName == null || materialName.isBlank()) {
                return false;
            }
            return materials.contains(materialName.trim().toLowerCase(Locale.ROOT));
        }

        public boolean matchesEntity(String entityName) {
            if (entities.isEmpty()) {
                return true;
            }
            if (entityName == null || entityName.isBlank()) {
                return false;
            }
            return entities.contains(entityName.trim().toUpperCase(Locale.ROOT));
        }

        public boolean matchesState(String stateName) {
            if (states.isEmpty()) {
                return true;
            }
            if (stateName == null || stateName.isBlank()) {
                return false;
            }
            return states.contains(stateName.trim().toUpperCase(Locale.ROOT));
        }
    }

    public record MobClassification(
            Set<String> passiveInclude,
            Set<String> passiveExclude,
            Set<String> hostileInclude,
            Set<String> hostileExclude,
            Set<String> bossInclude,
            Set<String> bossExclude
    ) {
        public MobClassification {
            passiveInclude = normalizeUpper(passiveInclude);
            passiveExclude = normalizeUpper(passiveExclude);
            hostileInclude = normalizeUpper(hostileInclude);
            hostileExclude = normalizeUpper(hostileExclude);
            bossInclude = normalizeUpper(bossInclude);
            bossExclude = normalizeUpper(bossExclude);
        }

        public static MobClassification defaults() {
            return new MobClassification(Set.of(), Set.of(), Set.of(), Set.of(), Set.of("WITHER", "ENDER_DRAGON", "WARDEN"), Set.of());
        }
    }

    private static Set<String> normalizeUpper(Set<String> source) {
        if (source == null || source.isEmpty()) {
            return Set.of();
        }
        return source.stream()
                .filter(item -> item != null && !item.isBlank())
                .map(item -> item.trim().toUpperCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());
    }

    private static Set<String> normalizeLower(Set<String> source) {
        if (source == null || source.isEmpty()) {
            return Set.of();
        }
        return source.stream()
                .filter(item -> item != null && !item.isBlank())
                .map(item -> item.trim().toLowerCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());
    }
}
