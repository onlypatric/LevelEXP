package it.patric.levelexp.integration.progression;

import java.util.Objects;
import java.util.UUID;
import java.util.function.LongSupplier;

public class ProgressionPolicyEngine {

    private final ProgressionConfigModel config;
    private final ProgressionRateLimiterRegistry registry;
    private final ProgressionReasonBuilder reasonBuilder;
    private final LongSupplier nowProvider;

    public ProgressionPolicyEngine(
            ProgressionConfigModel config,
            ProgressionRateLimiterRegistry registry,
            ProgressionReasonBuilder reasonBuilder
    ) {
        this(config, registry, reasonBuilder, System::currentTimeMillis);
    }

    ProgressionPolicyEngine(
            ProgressionConfigModel config,
            ProgressionRateLimiterRegistry registry,
            ProgressionReasonBuilder reasonBuilder,
            LongSupplier nowProvider
    ) {
        this.config = Objects.requireNonNull(config, "config");
        this.registry = Objects.requireNonNull(registry, "registry");
        this.reasonBuilder = Objects.requireNonNull(reasonBuilder, "reasonBuilder");
        this.nowProvider = Objects.requireNonNull(nowProvider, "nowProvider");
    }

    public PolicyDecision evaluate(PlayerContext context, String sourceKey, String subtype, int playerLevel) {
        return evaluate(context, sourceKey, subtype, playerLevel, null);
    }

    public PolicyDecision evaluate(PlayerContext context, String sourceKey, String subtype, int playerLevel, Long baseOverride) {
        if (context == null || sourceKey == null || sourceKey.isBlank()) {
            return PolicyDecision.rejected("invalid-context");
        }
        if (!config.enabled()) {
            return PolicyDecision.rejected("progression-disabled");
        }

        ProgressionConfigModel.SourceSettings source = config.source(sourceKey);
        if (source == null) {
            return PolicyDecision.rejected("unknown-source");
        }
        if (!source.enabled()) {
            return PolicyDecision.rejected("source-disabled");
        }
        if (config.global().antiSpam().isIgnoredGameMode(context.gameModeName())) {
            return PolicyDecision.rejected("ignored-gamemode");
        }
        if (!config.global().antiSpam().isWorldAllowed(context.worldName())) {
            return PolicyDecision.rejected("world-filtered");
        }

        long base = baseOverride != null ? Math.max(0L, baseOverride) : source.basePoints();
        if (base <= 0L) {
            return PolicyDecision.rejected("zero-base");
        }

        double backoffMultiplier = resolveBackoffMultiplier(playerLevel, source);
        if (backoffMultiplier <= 0D) {
            return PolicyDecision.rejected("hard-cap");
        }

        double raw = base * config.global().globalMultiplier() * backoffMultiplier;
        if (raw <= 0D) {
            return PolicyDecision.rejected("zero-raw");
        }
        long awarded = Math.max(1L, (long) Math.floor(raw));

        if (source.applyAntiSpam() && config.global().antiSpam().enabled()) {
            long nowMs = nowProvider.getAsLong();
            PlayerProgressionRateState state = registry.stateFor(context.playerId(), nowMs);

            if (!state.isCooldownPassed(sourceKey, nowMs, source.cooldownMs(), source.bucketCapacity())) {
                return PolicyDecision.rejected("cooldown");
            }
            if (!state.consumeToken(sourceKey, nowMs, source.bucketCapacity(), source.bucketRefillPerSec(), source.bucketCost())) {
                return PolicyDecision.rejected("bucket-empty");
            }
            awarded = state.applySoftHardCap(nowMs, awarded, config.global().antiSpam());
            if (awarded <= 0L) {
                return PolicyDecision.rejected("soft-hard-cap");
            }
            state.registerAward(sourceKey, nowMs, awarded, source.bucketCapacity());
        }

        return PolicyDecision.accepted(awarded, reasonBuilder.build(sourceKey, subtype));
    }

    public void removePlayerState(UUID playerId) {
        registry.remove(playerId);
    }

    public void cleanupExpiredStates() {
        registry.cleanupExpired(nowProvider.getAsLong(), config.global().antiSpam().playerStateTtlSeconds());
    }

    private double resolveBackoffMultiplier(int playerLevel, ProgressionConfigModel.SourceSettings source) {
        int safeLevel = Math.max(1, playerLevel);
        int hardCap = source.hardCapLevel();
        int backoff = source.backoffStartLevel();

        if (hardCap > 0 && safeLevel >= hardCap) {
            return 0D;
        }
        if (backoff <= 0 || hardCap <= 0 || hardCap <= backoff || safeLevel < backoff) {
            return 1D;
        }

        double progress = (safeLevel - backoff) / (double) (hardCap - backoff);
        progress = Math.max(0D, Math.min(1D, progress));
        double multiplier = 1D - progress;
        return Math.max(0D, Math.min(1D, multiplier));
    }

    public record PlayerContext(UUID playerId, String worldName, String gameModeName) {
        public PlayerContext {
            Objects.requireNonNull(playerId, "playerId");
        }
    }

    public record PolicyDecision(boolean accepted, long awardedPoints, String reason, String rejectReason) {
        public static PolicyDecision accepted(long awardedPoints, String reason) {
            return new PolicyDecision(true, Math.max(0L, awardedPoints), reason, "");
        }

        public static PolicyDecision rejected(String rejectReason) {
            return new PolicyDecision(false, 0L, "", rejectReason == null ? "rejected" : rejectReason);
        }
    }
}
