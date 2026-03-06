package it.patric.levelexp.core.domain;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class RewardPolicyService {

    public enum ReplayPolicy {
        ONE_TIME,
        ALWAYS
    }

    private final Map<UUID, Set<Integer>> awardedLevels = new ConcurrentHashMap<>();

    public boolean shouldDispatch(UUID playerId, int level, ReplayPolicy policy) {
        if (policy == ReplayPolicy.ALWAYS) {
            return true;
        }
        return !awardedLevels.getOrDefault(playerId, Set.of()).contains(level);
    }

    public void markAwarded(UUID playerId, int level) {
        awardedLevels.compute(playerId, (ignored, current) -> {
            Set<Integer> out = current == null ? new HashSet<>() : new HashSet<>(current);
            out.add(level);
            return out;
        });
    }

    public Set<Integer> awardedLevels(UUID playerId) {
        return Set.copyOf(awardedLevels.getOrDefault(playerId, Set.of()));
    }

    public void replaceAwardedLevels(UUID playerId, Set<Integer> levels) {
        awardedLevels.put(playerId, new HashSet<>(levels));
    }
}
