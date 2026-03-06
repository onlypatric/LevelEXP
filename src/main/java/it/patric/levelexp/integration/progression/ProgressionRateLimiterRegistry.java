package it.patric.levelexp.integration.progression;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ProgressionRateLimiterRegistry {

    private final Map<UUID, PlayerProgressionRateState> states = new ConcurrentHashMap<>();

    public PlayerProgressionRateState stateFor(UUID playerId, long nowMs) {
        return states.computeIfAbsent(playerId, ignored -> new PlayerProgressionRateState(playerId, nowMs));
    }

    public void remove(UUID playerId) {
        states.remove(playerId);
    }

    public void cleanupExpired(long nowMs, long ttlSeconds) {
        long ttlMs = Math.max(30L, ttlSeconds) * 1000L;
        states.entrySet().removeIf(entry -> nowMs - entry.getValue().lastSeenAtMs() > ttlMs);
    }

    public int size() {
        return states.size();
    }
}
