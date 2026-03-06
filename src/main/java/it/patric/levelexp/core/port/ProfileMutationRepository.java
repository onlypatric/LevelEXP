package it.patric.levelexp.core.port;

import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.api.model.LevelProgressSnapshot;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import it.patric.levelexp.core.domain.LevelStateResolver;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface ProfileMutationRepository extends ProfileRepository {

    MutationResult mutatePlayer(
            UUID playerId,
            MutationCommand command,
            LevelCurveCalculator levelCurveCalculator,
            LevelStateResolver levelStateResolver
    );

    enum OperationType {
        ADD_POINTS,
        REMOVE_POINTS,
        SET_POINTS,
        SET_LEVEL,
        RECOMPUTE,
        SET_BOSSBAR
    }

    record MutationCommand(
            OperationType operationType,
            long amount,
            long absolutePoints,
            int targetLevel,
            boolean bossBarEnabled,
            String reason,
            boolean rewardsOneTime
    ) {
        public static MutationCommand addPoints(long amount, String reason, boolean rewardsOneTime) {
            return new MutationCommand(OperationType.ADD_POINTS, amount, 0L, 1, true, reason, rewardsOneTime);
        }

        public static MutationCommand removePoints(long amount, String reason, boolean rewardsOneTime) {
            return new MutationCommand(OperationType.REMOVE_POINTS, amount, 0L, 1, true, reason, rewardsOneTime);
        }

        public static MutationCommand setPoints(long absolutePoints, String reason, boolean rewardsOneTime) {
            return new MutationCommand(OperationType.SET_POINTS, 0L, absolutePoints, 1, true, reason, rewardsOneTime);
        }

        public static MutationCommand setLevel(int targetLevel, String reason, boolean rewardsOneTime) {
            return new MutationCommand(OperationType.SET_LEVEL, 0L, 0L, targetLevel, true, reason, rewardsOneTime);
        }

        public static MutationCommand recompute(String reason, boolean rewardsOneTime) {
            return new MutationCommand(OperationType.RECOMPUTE, 0L, 0L, 1, true, reason, rewardsOneTime);
        }

        public static MutationCommand setBossBar(boolean enabled, String reason) {
            return new MutationCommand(OperationType.SET_BOSSBAR, 0L, 0L, 1, enabled, reason, true);
        }
    }

    record MutationResult(
            LevelProfile beforeProfile,
            LevelProfile afterProfile,
            LevelProgressSnapshot snapshot,
            List<Integer> levelsToReward,
            Set<Integer> awardedLevelsAfter,
            boolean pointsChanged,
            boolean bossBarChanged,
            boolean noOp,
            long clusterChangeId
    ) {
        public MutationResult {
            levelsToReward = List.copyOf(levelsToReward);
            awardedLevelsAfter = Set.copyOf(awardedLevelsAfter);
        }
    }
}
