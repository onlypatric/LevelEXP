package it.patric.levelexp.integration.progression;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

class PlayerProgressionRateState {

    private final UUID playerId;
    private final Map<String, EventRateState> eventStates = new ConcurrentHashMap<>();

    private long windowStartMs;
    private long awardedInWindow;
    private long lastSeenAtMs;

    PlayerProgressionRateState(UUID playerId, long nowMs) {
        this.playerId = playerId;
        this.windowStartMs = nowMs;
        this.lastSeenAtMs = nowMs;
    }

    synchronized boolean isCooldownPassed(String eventKey, long nowMs, long cooldownMs, double capacity) {
        EventRateState state = state(eventKey, nowMs, capacity);
        touch(nowMs);
        if (cooldownMs <= 0L || state.lastAwardAtMs < 0L) {
            return true;
        }
        return nowMs - state.lastAwardAtMs >= cooldownMs;
    }

    synchronized boolean consumeToken(String eventKey, long nowMs, double capacity, double refillPerSec, double cost) {
        EventRateState state = state(eventKey, nowMs, capacity);
        touch(nowMs);
        state.refill(nowMs, capacity, refillPerSec);
        if (state.tokens + 0.000001D < cost) {
            return false;
        }
        state.tokens = Math.max(0D, state.tokens - cost);
        return true;
    }

    synchronized long applySoftHardCap(long nowMs, long basePoints, ProgressionConfigModel.AntiSpamSettings antiSpamSettings) {
        rollWindow(nowMs);
        long current = awardedInWindow;
        long soft = antiSpamSettings.softCapPointsPerMin();
        long hard = antiSpamSettings.hardCapPointsPerMin();

        if (hard <= 0L || current >= hard) {
            return 0L;
        }
        long remainingHard = hard - current;

        if (current < soft || hard == soft) {
            return Math.max(0L, Math.min(basePoints, remainingHard));
        }

        double progress = (current - soft) / (double) (hard - soft);
        progress = Math.max(0D, Math.min(1D, progress));
        double multiplier = 1D - progress * (1D - antiSpamSettings.minSoftMultiplier());
        long scaled = (long) Math.floor(basePoints * multiplier);
        if (scaled < 0L) {
            scaled = 0L;
        }
        return Math.max(0L, Math.min(scaled, remainingHard));
    }

    synchronized void registerAward(String eventKey, long nowMs, long awardedPoints, double capacity) {
        rollWindow(nowMs);
        awardedInWindow += Math.max(0L, awardedPoints);
        EventRateState state = state(eventKey, nowMs, capacity);
        state.lastAwardAtMs = nowMs;
        touch(nowMs);
    }

    synchronized long lastSeenAtMs() {
        return lastSeenAtMs;
    }

    @SuppressWarnings("unused")
    UUID playerId() {
        return playerId;
    }

    private EventRateState state(String eventKey, long nowMs, double capacity) {
        return eventStates.computeIfAbsent(eventKey, ignored -> new EventRateState(capacity, nowMs));
    }

    private void rollWindow(long nowMs) {
        if (nowMs - windowStartMs >= 60_000L) {
            windowStartMs = nowMs;
            awardedInWindow = 0L;
        }
    }

    private void touch(long nowMs) {
        lastSeenAtMs = nowMs;
    }

    private static final class EventRateState {
        private double tokens;
        private long lastRefillAtMs;
        private long lastAwardAtMs = -1L;

        private EventRateState(double initialCapacity, long nowMs) {
            this.tokens = Math.max(0D, initialCapacity);
            this.lastRefillAtMs = nowMs;
        }

        private void refill(long nowMs, double capacity, double refillPerSec) {
            if (nowMs <= lastRefillAtMs) {
                return;
            }
            double elapsedSec = (nowMs - lastRefillAtMs) / 1000D;
            tokens = Math.min(capacity, tokens + (elapsedSec * Math.max(0D, refillPerSec)));
            lastRefillAtMs = nowMs;
        }
    }
}
