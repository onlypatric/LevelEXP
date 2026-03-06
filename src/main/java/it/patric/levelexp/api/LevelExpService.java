package it.patric.levelexp.api;

import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.api.model.LevelProgressSnapshot;
import it.patric.levelexp.api.reward.RewardCallback;
import java.util.UUID;

public interface LevelExpService {

    LevelProfile getProfile(UUID playerId);

    LevelProgressSnapshot addPoints(UUID playerId, long amount, String reason);

    LevelProgressSnapshot removePoints(UUID playerId, long amount, String reason);

    LevelProgressSnapshot setPoints(UUID playerId, long absolutePoints, String reason);

    LevelProgressSnapshot setLevel(UUID playerId, int level, String reason, boolean recalcPoints);

    LevelProgressSnapshot recompute(UUID playerId, String reason);

    boolean setBossBarEnabled(UUID playerId, boolean enabled);

    void registerRewardCallback(String key, RewardCallback callback);
}
