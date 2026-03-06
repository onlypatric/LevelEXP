package it.patric.levelexp.integration.vanilla;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VanillaHookPolicyEngineTest {

    @Test
    void shouldApplyCooldownAndTokenBucket() {
        AtomicLong now = new AtomicLong(1_000L);
        HookRateLimiterRegistry registry = new HookRateLimiterRegistry();
        VanillaHookPolicyEngine engine = new VanillaHookPolicyEngine(
                configFor(new VanillaHookConfigModel.EventSettings(true, 10, 1000, 1, 0.0, 1.0)),
                registry,
                new VanillaReasonBuilder(),
                now::get
        );
        VanillaHookPolicyEngine.PlayerContext player = new VanillaHookPolicyEngine.PlayerContext(
                java.util.UUID.randomUUID(),
                "world",
                "SURVIVAL"
        );

        VanillaHookPolicyEngine.HookDecision first = engine.evaluate(player, "block_break", "stone");
        assertTrue(first.accepted());
        assertEquals(10L, first.awardedPoints());

        now.set(1_500L);
        VanillaHookPolicyEngine.HookDecision second = engine.evaluate(player, "block_break", "stone");
        assertFalse(second.accepted());

        now.set(2_500L);
        VanillaHookPolicyEngine.HookDecision third = engine.evaluate(player, "block_break", "stone");
        assertFalse(third.accepted(), "token bucket should reject due zero refill");
    }

    @Test
    void shouldApplySoftAndHardCap() {
        AtomicLong now = new AtomicLong(10_000L);
        HookRateLimiterRegistry registry = new HookRateLimiterRegistry();
        VanillaHookPolicyEngine engine = new VanillaHookPolicyEngine(
                configFor(
                        new VanillaHookConfigModel.EventSettings(true, 10, 0, 50, 50, 1.0),
                        new VanillaHookConfigModel.AntiSpamSettings(
                                true,
                                10L,
                                15L,
                                0.25D,
                                200L,
                                900L,
                                Set.of("CREATIVE", "SPECTATOR"),
                                Set.of()
                        )
                ),
                registry,
                new VanillaReasonBuilder(),
                now::get
        );
        VanillaHookPolicyEngine.PlayerContext player = new VanillaHookPolicyEngine.PlayerContext(
                java.util.UUID.randomUUID(),
                "world",
                "SURVIVAL"
        );

        assertEquals(10L, engine.evaluate(player, "block_break", "stone").awardedPoints());
        now.addAndGet(10);
        assertEquals(5L, engine.evaluate(player, "block_break", "stone").awardedPoints());
        now.addAndGet(10);
        assertFalse(engine.evaluate(player, "block_break", "stone").accepted());
    }

    @Test
    void shouldRejectWhenWorldOrGamemodeIsFiltered() {
        AtomicLong now = new AtomicLong(1_000L);
        HookRateLimiterRegistry registry = new HookRateLimiterRegistry();
        VanillaHookPolicyEngine engine = new VanillaHookPolicyEngine(
                configFor(
                        new VanillaHookConfigModel.EventSettings(true, 10, 0, 10, 10, 1.0),
                        new VanillaHookConfigModel.AntiSpamSettings(
                                true,
                                120L,
                                180L,
                                0.25D,
                                200L,
                                900L,
                                Set.of("CREATIVE", "SPECTATOR"),
                                Set.of("world")
                        )
                ),
                registry,
                new VanillaReasonBuilder(),
                now::get
        );

        VanillaHookPolicyEngine.PlayerContext creative = new VanillaHookPolicyEngine.PlayerContext(
                java.util.UUID.randomUUID(),
                "world",
                "CREATIVE"
        );
        assertFalse(engine.evaluate(creative, "block_break", "stone").accepted());

        VanillaHookPolicyEngine.PlayerContext wrongWorld = new VanillaHookPolicyEngine.PlayerContext(
                java.util.UUID.randomUUID(),
                "nether",
                "SURVIVAL"
        );
        assertFalse(engine.evaluate(wrongWorld, "block_break", "stone").accepted());
    }

    @Test
    void shouldFallbackReasonSubtypeToUnknownWhenMissing() {
        AtomicLong now = new AtomicLong(1_000L);
        HookRateLimiterRegistry registry = new HookRateLimiterRegistry();
        VanillaHookPolicyEngine engine = new VanillaHookPolicyEngine(
                configFor(new VanillaHookConfigModel.EventSettings(true, 10, 0, 10, 10, 1.0)),
                registry,
                new VanillaReasonBuilder(),
                now::get
        );
        VanillaHookPolicyEngine.PlayerContext player = new VanillaHookPolicyEngine.PlayerContext(
                java.util.UUID.randomUUID(),
                "world",
                "SURVIVAL"
        );

        VanillaHookPolicyEngine.HookDecision decision = engine.evaluate(player, "kill", null);
        assertTrue(decision.accepted());
        assertEquals("hook:kill:unknown", decision.reason());
    }

    private VanillaHookConfigModel configFor(VanillaHookConfigModel.EventSettings eventSettings) {
        return configFor(eventSettings, defaultAntiSpam());
    }

    private VanillaHookConfigModel configFor(
            VanillaHookConfigModel.EventSettings eventSettings,
            VanillaHookConfigModel.AntiSpamSettings antiSpamSettings
    ) {
        return new VanillaHookConfigModel(
                true,
                "balanced",
                antiSpamSettings,
                Map.of(
                        "kill", eventSettings,
                        "block_break", eventSettings,
                        "fishing", eventSettings,
                        "smelting", eventSettings,
                        "crafting", eventSettings
                )
        );
    }

    private VanillaHookConfigModel.AntiSpamSettings defaultAntiSpam() {
        return new VanillaHookConfigModel.AntiSpamSettings(
                true,
                120L,
                180L,
                0.25D,
                6000L,
                900L,
                Set.of("CREATIVE", "SPECTATOR"),
                Set.of()
        );
    }
}
