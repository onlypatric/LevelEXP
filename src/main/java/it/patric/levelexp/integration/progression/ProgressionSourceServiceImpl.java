package it.patric.levelexp.integration.progression;

import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.api.model.LevelProgressSnapshot;
import it.patric.levelexp.api.progression.ProgressionSourceService;
import it.patric.levelexp.api.progression.SourceAwardResult;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import it.patric.levelexp.core.port.ProfileRepository;
import it.patric.levelexp.infrastructure.storage.StorageUnavailableException;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class ProgressionSourceServiceImpl implements ProgressionSourceService {

    private final JavaPlugin plugin;
    private final LevelExpService levelExpService;
    private final ProfileRepository profileRepository;
    private final LevelCurveCalculator levelCurveCalculator;
    private final ProgressionConfigModel config;
    private final ProgressionReasonBuilder reasonBuilder;
    private final ProgressionPolicyEngine policyEngine;
    private final PlayerActivityTracker activityTracker;

    public ProgressionSourceServiceImpl(
            JavaPlugin plugin,
            LevelExpService levelExpService,
            ProfileRepository profileRepository,
            LevelCurveCalculator levelCurveCalculator,
            ProgressionConfigModel config,
            ProgressionReasonBuilder reasonBuilder,
            ProgressionPolicyEngine policyEngine,
            PlayerActivityTracker activityTracker
    ) {
        this.plugin = plugin;
        this.levelExpService = levelExpService;
        this.profileRepository = profileRepository;
        this.levelCurveCalculator = levelCurveCalculator;
        this.config = config;
        this.reasonBuilder = reasonBuilder;
        this.policyEngine = policyEngine;
        this.activityTracker = activityTracker;
    }

    @Override
    public SourceAwardResult award(Player player, String sourceKey, String subtype) {
        if (player == null) {
            return SourceAwardResult.rejected(sourceKey, "player-null");
        }
        return award(
                player.getUniqueId(),
                sourceKey,
                subtype,
                player.getWorld() == null ? null : player.getWorld().getName(),
                player.getGameMode() == null ? null : player.getGameMode().name()
        );
    }

    @Override
    public SourceAwardResult award(UUID playerId, String sourceKey, String subtype, String worldName, String gameModeName) {
        String normalizedSource = normalizeSource(sourceKey);
        if (playerId == null || normalizedSource.isBlank()) {
            return SourceAwardResult.rejected(normalizedSource, "invalid-request");
        }
        if (!config.enabled()) {
            return SourceAwardResult.rejected(normalizedSource, "progression-disabled");
        }

        try {
            LevelProfile profile = levelExpService.getProfile(playerId);
            Long dynamicBase = resolveDynamicBase(normalizedSource, subtype, profile.level());

            ProgressionPolicyEngine.PolicyDecision decision = policyEngine.evaluate(
                    new ProgressionPolicyEngine.PlayerContext(playerId, worldName, gameModeName),
                    normalizedSource,
                    resolveSubtypeForSource(normalizedSource, subtype),
                    profile.level(),
                    dynamicBase
            );
            if (!decision.accepted()) {
                return SourceAwardResult.rejected(normalizedSource, decision.rejectReason());
            }

            ProgressionConfigModel.SourceSettings sourceSettings = config.source(normalizedSource);
            if (sourceSettings != null && sourceSettings.oneShot()) {
                String claimKey = reasonBuilder.sanitizeClaimKey(subtype);
                boolean claimed = profileRepository.tryClaimProgressionKey(playerId, normalizedSource, claimKey);
                if (!claimed) {
                    return SourceAwardResult.rejected(normalizedSource, "already-claimed");
                }
            }

            LevelProgressSnapshot snapshot = levelExpService.addPoints(playerId, decision.awardedPoints(), decision.reason());
            return SourceAwardResult.accepted(normalizedSource, decision.awardedPoints(), decision.reason(), snapshot);
        } catch (StorageUnavailableException ex) {
            if (plugin != null) {
                plugin.getLogger().warning("Progression award skipped due storage unavailable backend=" + ex.backendId());
            }
            return SourceAwardResult.rejected(normalizedSource, "storage-unavailable:" + ex.backendId());
        } catch (RuntimeException ex) {
            if (plugin != null) {
                plugin.getLogger().warning("Progression award failed source=" + normalizedSource + " cause=" + ex.getMessage());
            }
            return SourceAwardResult.rejected(normalizedSource, "runtime-error");
        }
    }

    public void markActivity(UUID playerId) {
        if (playerId == null) {
            return;
        }
        activityTracker.markActivity(playerId, System.currentTimeMillis());
    }

    public boolean shouldAwardPlaytime(UUID playerId) {
        long now = System.currentTimeMillis();
        return activityTracker.shouldAwardPlaytime(
                playerId,
                now,
                config.global().playtimeIntervalSeconds() * 1000L,
                config.global().playtimeActiveWindowSeconds() * 1000L
        );
    }

    public void markPlaytimeAwarded(UUID playerId) {
        activityTracker.markPlaytimeAwarded(playerId, System.currentTimeMillis());
    }

    public boolean rememberBiomeAndDetectChange(UUID playerId, String biomeKey) {
        return activityTracker.rememberBiomeAndDetectChange(playerId, biomeKey);
    }

    public void removePlayerState(UUID playerId) {
        if (playerId == null) {
            return;
        }
        activityTracker.remove(playerId);
        policyEngine.removePlayerState(playerId);
    }

    public void cleanupStates() {
        policyEngine.cleanupExpiredStates();
        activityTracker.cleanup(
                System.currentTimeMillis(),
                config.global().antiSpam().playerStateTtlSeconds() * 1000L
        );
    }

    public ProgressionConfigModel config() {
        return config;
    }

    private Long resolveDynamicBase(String sourceKey, String subtype, int playerLevel) {
        if (!ProgressionConfigModel.SOURCE_NEW_BIOME.equals(sourceKey)) {
            return null;
        }
        long tenPct = Math.round(levelCurveCalculator.pointsRequiredToAdvanceFrom(Math.max(1, playerLevel)) * 0.10D);
        long floor = Math.max(1L, levelCurveCalculator.pointsRequiredForLevel(2) - levelCurveCalculator.pointsRequiredForLevel(1));
        return Math.max(tenPct, floor);
    }

    private String resolveSubtypeForSource(String sourceKey, String subtype) {
        ProgressionConfigModel.SourceSettings sourceSettings = config.source(sourceKey);
        if (sourceSettings == null) {
            return subtype;
        }
        return switch (sourceSettings.subtypeMode()) {
            case "fixed" -> sourceSettings.fixedSubtype();
            default -> subtype;
        };
    }

    private String normalizeSource(String sourceKey) {
        if (sourceKey == null || sourceKey.isBlank()) {
            return "";
        }
        return sourceKey.trim().toLowerCase(Locale.ROOT);
    }
}
