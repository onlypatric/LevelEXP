package it.patric.levelexp.core.domain;

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class LevelCurveCalculator {

    private final long basePoints;
    private final double growthFactor;
    private final PiecewiseSettings piecewiseSettings;
    private final Map<Integer, Long> thresholdOverrides;
    private final ConcurrentMap<Integer, Long> thresholdCache = new ConcurrentHashMap<>();

    public LevelCurveCalculator(long basePoints, double growthFactor) {
        this(basePoints, growthFactor, Map.of(), PiecewiseSettings.disabled());
    }

    public LevelCurveCalculator(long basePoints, double growthFactor, Map<Integer, Long> thresholdOverrides) {
        this(basePoints, growthFactor, thresholdOverrides, PiecewiseSettings.disabled());
    }

    public LevelCurveCalculator(long basePoints,
                                double growthFactor,
                                Map<Integer, Long> thresholdOverrides,
                                PiecewiseSettings piecewiseSettings) {
        this.basePoints = Math.max(1L, basePoints);
        this.growthFactor = Math.max(1.01D, growthFactor);
        this.piecewiseSettings = piecewiseSettings == null ? PiecewiseSettings.disabled() : piecewiseSettings;
        this.thresholdOverrides = sanitizeOverrides(thresholdOverrides);
        this.thresholdCache.put(1, 0L);
    }

    public long basePoints() {
        return basePoints;
    }

    public double growthFactor() {
        return growthFactor;
    }

    public PiecewiseSettings piecewiseSettings() {
        return piecewiseSettings;
    }

    public long pointsRequiredToAdvanceFrom(int level) {
        int safeLevel = Math.max(1, level);
        long current = pointsRequiredForLevel(safeLevel);
        long next = pointsRequiredForLevel(safeLevel + 1);
        long step = next - current;
        return Math.max(1L, step);
    }

    public long defaultPointsRequiredToAdvanceFrom(int level) {
        return Math.max(1L, defaultAdvance(level));
    }

    public long pointsRequiredForLevel(int level) {
        int safeLevel = Math.max(1, level);
        Long cached = thresholdCache.get(safeLevel);
        if (cached != null) {
            return cached;
        }
        synchronized (thresholdCache) {
            Long recheck = thresholdCache.get(safeLevel);
            if (recheck != null) {
                return recheck;
            }
            for (int currentLevel = 2; currentLevel <= safeLevel; currentLevel++) {
                if (thresholdCache.containsKey(currentLevel)) {
                    continue;
                }
                long previousThreshold = thresholdCache.getOrDefault(currentLevel - 1, 0L);
                Long overrideThreshold = thresholdOverrides.get(currentLevel);
                long threshold = (overrideThreshold != null && overrideThreshold > previousThreshold)
                        ? overrideThreshold
                        : safeAdd(previousThreshold, defaultAdvance(currentLevel - 1));
                thresholdCache.put(currentLevel, threshold);
            }
            return thresholdCache.getOrDefault(safeLevel, 0L);
        }
    }

    private long defaultAdvance(int level) {
        int safeLevel = Math.max(1, level);
        double raw;
        if (piecewiseSettings.enabled() && safeLevel > piecewiseSettings.postStartLevel()) {
            double anchor = basePoints * Math.pow(growthFactor, piecewiseSettings.postStartLevel() - 1);
            raw = anchor * Math.pow(piecewiseSettings.postGrowthFactor(), safeLevel - piecewiseSettings.postStartLevel());
        } else {
            raw = basePoints * Math.pow(growthFactor, safeLevel - 1);
        }
        return Math.max(1L, Math.round(raw));
    }

    private long safeAdd(long left, long right) {
        if (Long.MAX_VALUE - left < right) {
            return Long.MAX_VALUE;
        }
        return left + right;
    }

    private Map<Integer, Long> sanitizeOverrides(Map<Integer, Long> overrides) {
        if (overrides == null || overrides.isEmpty()) {
            return Map.of();
        }
        Map<Integer, Long> sanitized = new TreeMap<>();
        for (Map.Entry<Integer, Long> entry : overrides.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            int level = entry.getKey();
            long threshold = entry.getValue();
            if (level >= 2 && threshold > 0L) {
                sanitized.put(level, threshold);
            }
        }
        return Map.copyOf(sanitized);
    }

    public record PiecewiseSettings(boolean enabled, int postStartLevel, double postGrowthFactor) {
        public PiecewiseSettings {
            postStartLevel = Math.max(2, postStartLevel);
            postGrowthFactor = Math.max(1.01D, postGrowthFactor);
        }

        public static PiecewiseSettings disabled() {
            return new PiecewiseSettings(false, 50, 1.11D);
        }
    }
}
