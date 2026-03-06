package it.patric.levelexp.api.model;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public record LevelProfile(
        UUID playerId,
        long points,
        int level,
        long pointsIntoLevel,
        long pointsToNextLevel,
        boolean bossBarEnabled,
        Set<Integer> awardedLevels
) {
    public LevelProfile {
        awardedLevels = awardedLevels == null
                ? Collections.emptySet()
                : Collections.unmodifiableSet(new HashSet<>(awardedLevels));
    }

    public static LevelProfile empty(UUID playerId) {
        return new LevelProfile(playerId, 0L, 1, 0L, 0L, true, Set.of());
    }
}
