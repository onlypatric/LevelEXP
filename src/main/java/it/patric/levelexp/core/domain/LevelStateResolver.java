package it.patric.levelexp.core.domain;

public class LevelStateResolver {

    private final LevelCurveCalculator curveCalculator;
    private final int maxLevel;

    public LevelStateResolver(LevelCurveCalculator curveCalculator, int maxLevel) {
        this.curveCalculator = curveCalculator;
        this.maxLevel = maxLevel <= 0 ? Integer.MAX_VALUE : Math.max(1, maxLevel);
    }

    public ResolvedState resolve(long points) {
        long safePoints = Math.max(0L, points);
        int level = 1;

        while (level < maxLevel) {
            long threshold = curveCalculator.pointsRequiredForLevel(level);
            long nextThreshold = curveCalculator.pointsRequiredForLevel(level + 1);
            long toAdvance = Math.max(1L, nextThreshold - threshold);
            if (safePoints < nextThreshold) {
                long into = safePoints - threshold;
                double pct = toAdvance <= 0 ? 1.0D : (into / (double) toAdvance);
                return new ResolvedState(level, into, toAdvance, clampPct(pct), threshold, nextThreshold);
            }
            level++;
        }

        long threshold = curveCalculator.pointsRequiredForLevel(level);
        return new ResolvedState(level, 0L, 0L, 1.0D, threshold, threshold);
    }

    private double clampPct(double value) {
        if (value < 0.0D) {
            return 0.0D;
        }
        return Math.min(1.0D, value);
    }

    public record ResolvedState(
            int level,
            long pointsIntoLevel,
            long pointsToNextLevel,
            double progressPct,
            long currentLevelThreshold,
            long nextLevelThreshold
    ) {
    }
}
