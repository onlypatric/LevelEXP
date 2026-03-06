package it.patric.levelexp.api.model;

import java.util.UUID;

public record LevelProgressSnapshot(
        UUID playerId,
        long oldPoints,
        long newPoints,
        int oldLevel,
        int newLevel,
        long pointsIntoLevel,
        long pointsToNextLevel,
        double progressPct,
        String reason
) {
    public boolean levelChanged() {
        return oldLevel != newLevel;
    }

    public boolean levelUp() {
        return newLevel > oldLevel;
    }

    public boolean levelDown() {
        return newLevel < oldLevel;
    }
}
