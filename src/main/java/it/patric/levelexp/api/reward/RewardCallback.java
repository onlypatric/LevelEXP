package it.patric.levelexp.api.reward;

import it.patric.levelexp.api.model.LevelProgressSnapshot;
import java.util.UUID;

@FunctionalInterface
public interface RewardCallback {

    void onReward(UUID playerId, int level, LevelProgressSnapshot snapshot);
}
