package it.patric.levelexp.integration.vanilla;

import java.util.Objects;
import java.util.UUID;
import java.util.function.LongSupplier;

public class VanillaHookPolicyEngine {

    private final VanillaHookConfigModel config;
    private final HookRateLimiterRegistry registry;
    private final VanillaReasonBuilder reasonBuilder;
    private final LongSupplier nowProvider;

    public VanillaHookPolicyEngine(
            VanillaHookConfigModel config,
            HookRateLimiterRegistry registry,
            VanillaReasonBuilder reasonBuilder
    ) {
        this(config, registry, reasonBuilder, System::currentTimeMillis);
    }

    VanillaHookPolicyEngine(
            VanillaHookConfigModel config,
            HookRateLimiterRegistry registry,
            VanillaReasonBuilder reasonBuilder,
            LongSupplier nowProvider
    ) {
        this.config = Objects.requireNonNull(config, "config");
        this.registry = Objects.requireNonNull(registry, "registry");
        this.reasonBuilder = Objects.requireNonNull(reasonBuilder, "reasonBuilder");
        this.nowProvider = Objects.requireNonNull(nowProvider, "nowProvider");
    }

    public HookDecision evaluate(PlayerContext playerContext, String eventKey, String subtype) {
        if (playerContext == null || eventKey == null || eventKey.isBlank()) {
            return HookDecision.rejected();
        }
        VanillaHookConfigModel.EventSettings eventSettings = config.event(eventKey);
        if (!config.enabled() || eventSettings == null || !eventSettings.enabled() || eventSettings.weight() <= 0L) {
            return HookDecision.rejected();
        }
        if (config.antiSpam().isIgnoredGameMode(playerContext.gameModeName())) {
            return HookDecision.rejected();
        }
        if (!config.antiSpam().isWorldAllowed(playerContext.worldName())) {
            return HookDecision.rejected();
        }

        long nowMs = nowProvider.getAsLong();
        long awarded = eventSettings.weight();

        if (config.antiSpam().enabled()) {
            PlayerHookRateState state = registry.stateFor(playerContext.playerId(), nowMs);
            if (!state.isCooldownPassed(eventKey, nowMs, eventSettings.cooldownMs(), eventSettings.bucketCapacity())) {
                return HookDecision.rejected();
            }
            if (!state.consumeToken(
                    eventKey,
                    nowMs,
                    eventSettings.bucketCapacity(),
                    eventSettings.bucketRefillPerSec(),
                    eventSettings.bucketCost()
            )) {
                return HookDecision.rejected();
            }

            awarded = state.applySoftHardCap(nowMs, awarded, config.antiSpam());
            if (awarded <= 0L) {
                return HookDecision.rejected();
            }

            state.registerAward(eventKey, nowMs, awarded, eventSettings.bucketCapacity());
        }

        if (awarded <= 0L) {
            return HookDecision.rejected();
        }

        return HookDecision.accepted(awarded, reasonBuilder.build(eventKey, subtype));
    }

    public record PlayerContext(UUID playerId, String worldName, String gameModeName) {
        public PlayerContext {
            Objects.requireNonNull(playerId, "playerId");
        }
    }

    public record HookDecision(boolean accepted, long awardedPoints, String reason) {
        public static HookDecision accepted(long points, String reason) {
            return new HookDecision(true, Math.max(0L, points), reason);
        }

        public static HookDecision rejected() {
            return new HookDecision(false, 0L, null);
        }
    }
}
