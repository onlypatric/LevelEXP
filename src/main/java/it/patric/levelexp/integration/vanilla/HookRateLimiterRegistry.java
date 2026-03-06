package it.patric.levelexp.integration.vanilla;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class HookRateLimiterRegistry {

    private final Map<UUID, PlayerHookRateState> states = new ConcurrentHashMap<>();

    PlayerHookRateState stateFor(UUID playerId, long nowMs) {
        return states.computeIfAbsent(playerId, ignored -> new PlayerHookRateState(playerId, nowMs));
    }

    public void remove(UUID playerId) {
        if (playerId == null) {
            return;
        }
        states.remove(playerId);
    }

    public int cleanupExpired(long nowMs, long ttlSeconds) {
        long ttlMs = Math.max(1L, ttlSeconds) * 1000L;
        int removed = 0;
        for (PlayerHookRateState state : states.values()) {
            if (nowMs - state.lastSeenAtMs() <= ttlMs) {
                continue;
            }
            if (states.remove(state.playerId(), state)) {
                removed++;
            }
        }
        return removed;
    }

    int size() {
        return states.size();
    }
}
