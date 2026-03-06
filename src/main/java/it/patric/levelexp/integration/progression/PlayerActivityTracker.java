package it.patric.levelexp.integration.progression;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PlayerActivityTracker {

    private final Map<UUID, ActivityState> states = new ConcurrentHashMap<>();

    public void markActivity(UUID playerId, long nowMs) {
        states.compute(playerId, (ignored, state) -> {
            ActivityState next = state == null ? new ActivityState() : state;
            next.lastActivityAtMs = nowMs;
            next.lastSeenAtMs = nowMs;
            return next;
        });
    }

    public boolean shouldAwardPlaytime(UUID playerId, long nowMs, long intervalMs, long activeWindowMs) {
        ActivityState state = states.computeIfAbsent(playerId, ignored -> new ActivityState());
        state.lastSeenAtMs = nowMs;

        if (intervalMs > 0L && nowMs - state.lastPlaytimeAwardAtMs < intervalMs) {
            return false;
        }
        return nowMs - state.lastActivityAtMs <= activeWindowMs;
    }

    public void markPlaytimeAwarded(UUID playerId, long nowMs) {
        states.compute(playerId, (ignored, state) -> {
            ActivityState next = state == null ? new ActivityState() : state;
            next.lastPlaytimeAwardAtMs = nowMs;
            next.lastSeenAtMs = nowMs;
            return next;
        });
    }

    public boolean rememberBiomeAndDetectChange(UUID playerId, String biomeKey) {
        if (biomeKey == null || biomeKey.isBlank()) {
            return false;
        }
        String normalized = biomeKey.trim().toUpperCase(java.util.Locale.ROOT);
        ActivityState state = states.computeIfAbsent(playerId, ignored -> new ActivityState());
        if (state.lastBiomeKey == null || state.lastBiomeKey.isBlank()) {
            state.lastBiomeKey = normalized;
            return false;
        }
        if (state.lastBiomeKey.equals(normalized)) {
            return false;
        }
        state.lastBiomeKey = normalized;
        return true;
    }

    public void remove(UUID playerId) {
        states.remove(playerId);
    }

    public void cleanup(long nowMs, long ttlMs) {
        long effectiveTtl = Math.max(30_000L, ttlMs);
        states.entrySet().removeIf(entry -> nowMs - entry.getValue().lastSeenAtMs > effectiveTtl);
    }

    private static final class ActivityState {
        private long lastActivityAtMs = 0L;
        private long lastPlaytimeAwardAtMs = 0L;
        private long lastSeenAtMs = 0L;
        private String lastBiomeKey;
    }
}
