package it.patric.levelexp.integration.progression;

import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.api.model.LevelProgressSnapshot;
import it.patric.levelexp.api.progression.SourceAwardResult;
import it.patric.levelexp.api.reward.RewardCallback;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import it.patric.levelexp.core.port.ProfileRepository;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProgressionSourceServiceImplTest {

    @Test
    void shouldApplyOneShotBiomeClaim() {
        FakeProfileRepository repository = new FakeProfileRepository();
        FakeLevelExpService levelService = new FakeLevelExpService(10);
        LevelCurveCalculator curve = new LevelCurveCalculator(100, 1.2D);

        ProgressionConfigModel config = new ProgressionConfigModel(
                true,
                "grind_slow",
                new ProgressionConfigModel.GlobalSettings(1D, ProgressionConfigModel.AntiSpamSettings.defaults(), 300, 90),
                Map.of(
                        ProgressionConfigModel.SOURCE_NEW_BIOME,
                        new ProgressionConfigModel.SourceSettings(
                                true,
                                1,
                                0,
                                0,
                                0,
                                1,
                                1,
                                1,
                                "dynamic",
                                "",
                                ProgressionConfigModel.SourceFilters.empty(),
                                false,
                                true
                        )
                ),
                ProgressionConfigModel.MobClassification.defaults()
        );

        ProgressionSourceServiceImpl service = new ProgressionSourceServiceImpl(
                null,
                levelService,
                repository,
                curve,
                config,
                new ProgressionReasonBuilder(),
                new ProgressionPolicyEngine(config, new ProgressionRateLimiterRegistry(), new ProgressionReasonBuilder()),
                new PlayerActivityTracker()
        );

        UUID playerId = UUID.randomUUID();
        SourceAwardResult first = service.award(playerId, ProgressionConfigModel.SOURCE_NEW_BIOME, "PLAINS", "world", "SURVIVAL");
        SourceAwardResult second = service.award(playerId, ProgressionConfigModel.SOURCE_NEW_BIOME, "PLAINS", "world", "SURVIVAL");

        assertTrue(first.accepted());
        assertFalse(second.accepted());
        assertEquals("already-claimed", second.rejectReason());
    }

    @Test
    void biomeAwardShouldRespectDynamicFloorFormula() {
        FakeProfileRepository repository = new FakeProfileRepository();
        FakeLevelExpService levelService = new FakeLevelExpService(40);
        LevelCurveCalculator curve = new LevelCurveCalculator(100, 1.2D);

        ProgressionConfigModel config = new ProgressionConfigModel(
                true,
                "grind_slow",
                new ProgressionConfigModel.GlobalSettings(1D, ProgressionConfigModel.AntiSpamSettings.defaults(), 300, 90),
                Map.of(
                        ProgressionConfigModel.SOURCE_NEW_BIOME,
                        new ProgressionConfigModel.SourceSettings(
                                true,
                                1,
                                0,
                                0,
                                0,
                                1,
                                1,
                                1,
                                "dynamic",
                                "",
                                ProgressionConfigModel.SourceFilters.empty(),
                                false,
                                true
                        )
                ),
                ProgressionConfigModel.MobClassification.defaults()
        );

        ProgressionSourceServiceImpl service = new ProgressionSourceServiceImpl(
                null,
                levelService,
                repository,
                curve,
                config,
                new ProgressionReasonBuilder(),
                new ProgressionPolicyEngine(config, new ProgressionRateLimiterRegistry(), new ProgressionReasonBuilder()),
                new PlayerActivityTracker()
        );

        UUID playerId = UUID.randomUUID();
        SourceAwardResult result = service.award(playerId, ProgressionConfigModel.SOURCE_NEW_BIOME, "SAVANNA", "world", "SURVIVAL");

        long floor = curve.pointsRequiredForLevel(2) - curve.pointsRequiredForLevel(1);
        assertTrue(result.accepted(), () -> "rejectReason=" + result.rejectReason());
        assertTrue(result.awardedPoints() >= floor);
    }

    private static class FakeProfileRepository implements ProfileRepository {
        private final Set<String> claims = java.util.concurrent.ConcurrentHashMap.newKeySet();

        @Override
        public java.util.Optional<LevelProfile> load(UUID playerId) {
            return java.util.Optional.empty();
        }

        @Override
        public void save(LevelProfile profile) {
            // no-op
        }

        @Override
        public boolean setBossBarEnabled(UUID playerId, boolean enabled) {
            return true;
        }

        @Override
        public boolean tryClaimProgressionKey(UUID playerId, String sourceKey, String claimKey) {
            return claims.add(playerId + "::" + sourceKey + "::" + claimKey);
        }
    }

    private static class FakeLevelExpService implements LevelExpService {
        private final int level;
        private final ConcurrentMap<UUID, Long> points = new ConcurrentHashMap<>();

        private FakeLevelExpService(int level) {
            this.level = level;
        }

        @Override
        public LevelProfile getProfile(UUID playerId) {
            return new LevelProfile(playerId, points.getOrDefault(playerId, 0L), level, 0, 0, true, Set.of());
        }

        @Override
        public LevelProgressSnapshot addPoints(UUID playerId, long amount, String reason) {
            long old = points.getOrDefault(playerId, 0L);
            long next = old + amount;
            points.put(playerId, next);
            return new LevelProgressSnapshot(playerId, old, next, level, level, 0, 0, 0, reason);
        }

        @Override
        public LevelProgressSnapshot removePoints(UUID playerId, long amount, String reason) {
            throw new UnsupportedOperationException();
        }

        @Override
        public LevelProgressSnapshot setPoints(UUID playerId, long absolutePoints, String reason) {
            throw new UnsupportedOperationException();
        }

        @Override
        public LevelProgressSnapshot setLevel(UUID playerId, int level, String reason, boolean recalcPoints) {
            throw new UnsupportedOperationException();
        }

        @Override
        public LevelProgressSnapshot recompute(UUID playerId, String reason) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean setBossBarEnabled(UUID playerId, boolean enabled) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void registerRewardCallback(String key, RewardCallback callback) {
            throw new UnsupportedOperationException();
        }
    }
}
