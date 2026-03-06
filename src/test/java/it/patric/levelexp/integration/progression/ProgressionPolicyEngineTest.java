package it.patric.levelexp.integration.progression;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProgressionPolicyEngineTest {

    @Test
    void shouldApplyLinearBackoffAndHardCap() {
        ProgressionConfigModel model = baseConfig(new ProgressionConfigModel.SourceSettings(
                true,
                10,
                25,
                50,
                0,
                100,
                100,
                1,
                "dynamic",
                "",
                ProgressionConfigModel.SourceFilters.empty(),
                false,
                false
        ));

        ProgressionPolicyEngine engine = new ProgressionPolicyEngine(
                model,
                new ProgressionRateLimiterRegistry(),
                new ProgressionReasonBuilder(),
                () -> 1_000L
        );
        ProgressionPolicyEngine.PlayerContext player = new ProgressionPolicyEngine.PlayerContext(UUID.randomUUID(), "world", "SURVIVAL");

        ProgressionPolicyEngine.PolicyDecision noBackoff = engine.evaluate(player, "progress.mine_rare_ores", "diamond_ore", 10);
        assertTrue(noBackoff.accepted());

        ProgressionPolicyEngine.PolicyDecision midBackoff = engine.evaluate(player, "progress.mine_rare_ores", "diamond_ore", 37);
        assertTrue(midBackoff.accepted());
        assertTrue(midBackoff.awardedPoints() < noBackoff.awardedPoints());

        ProgressionPolicyEngine.PolicyDecision capped = engine.evaluate(player, "progress.mine_rare_ores", "diamond_ore", 50);
        assertFalse(capped.accepted());
        assertEquals("hard-cap", capped.rejectReason());
    }

    @Test
    void shouldFallbackSubtypeToUnknownInReason() {
        ProgressionConfigModel model = baseConfig(defaultSource());
        ProgressionPolicyEngine engine = new ProgressionPolicyEngine(
                model,
                new ProgressionRateLimiterRegistry(),
                new ProgressionReasonBuilder(),
                () -> 1_000L
        );

        ProgressionPolicyEngine.PolicyDecision decision = engine.evaluate(
                new ProgressionPolicyEngine.PlayerContext(UUID.randomUUID(), "world", "SURVIVAL"),
                "progress.mine_rare_ores",
                null,
                1
        );

        assertTrue(decision.accepted());
        assertEquals("hook:progress_mine_rare_ores:unknown", decision.reason());
    }

    private ProgressionConfigModel baseConfig(ProgressionConfigModel.SourceSettings sourceSettings) {
        return new ProgressionConfigModel(
                true,
                "grind_slow",
                new ProgressionConfigModel.GlobalSettings(
                        1D,
                        new ProgressionConfigModel.AntiSpamSettings(
                                true,
                                100,
                                120,
                                0.2,
                                6000,
                                900,
                                Set.of("CREATIVE", "SPECTATOR"),
                                Set.of()
                        ),
                        300,
                        90
                ),
                Map.of("progress.mine_rare_ores", sourceSettings),
                ProgressionConfigModel.MobClassification.defaults()
        );
    }

    private ProgressionConfigModel.SourceSettings defaultSource() {
        return new ProgressionConfigModel.SourceSettings(
                true,
                4,
                25,
                50,
                0,
                100,
                100,
                1,
                "dynamic",
                "",
                ProgressionConfigModel.SourceFilters.empty(),
                false,
                false
        );
    }
}
