package it.patric.levelexp.core.service;

import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.event.LevelChangedEvent;
import it.patric.levelexp.api.event.LevelDownEvent;
import it.patric.levelexp.api.event.LevelUpEvent;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.api.model.LevelProgressSnapshot;
import it.patric.levelexp.api.reward.RewardCallback;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import it.patric.levelexp.core.domain.LevelStateResolver;
import it.patric.levelexp.core.domain.RewardPolicyService;
import it.patric.levelexp.core.port.ProfileMutationRepository;
import it.patric.levelexp.core.port.ProfileRepository;
import it.patric.levelexp.infrastructure.storage.StorageUnavailableException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public class LevelExpServiceImpl implements LevelExpService {

    private final JavaPlugin plugin;
    private final ProfileRepository profileRepository;
    private final LevelCurveCalculator levelCurveCalculator;
    private final LevelStateResolver levelStateResolver;
    private final RewardPolicyService rewardPolicyService;
    private final RewardDispatchService rewardDispatchService;
    private final BossBarFacade bossBarFacade;
    private final ProfileMutationRepository profileMutationRepository;
    private final ConcurrentMap<UUID, ReentrantLock> locksByPlayer = new ConcurrentHashMap<>();

    public LevelExpServiceImpl(JavaPlugin plugin,
                               ProfileRepository profileRepository,
                               LevelCurveCalculator levelCurveCalculator,
                               LevelStateResolver levelStateResolver,
                               RewardPolicyService rewardPolicyService,
                               RewardDispatchService rewardDispatchService,
                               BossBarFacade bossBarFacade) {
        this.plugin = plugin;
        this.profileRepository = profileRepository;
        this.levelCurveCalculator = levelCurveCalculator;
        this.levelStateResolver = levelStateResolver;
        this.rewardPolicyService = rewardPolicyService;
        this.rewardDispatchService = rewardDispatchService;
        this.bossBarFacade = bossBarFacade;
        this.profileMutationRepository = profileRepository instanceof ProfileMutationRepository mutationRepository
                ? mutationRepository
                : null;
    }

    @Override
    public LevelProfile getProfile(UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return withPlayerLock(playerId, () -> normalize(loadProfile(playerId)));
    }

    @Override
    public LevelProgressSnapshot addPoints(UUID playerId, long amount, String reason) {
        Objects.requireNonNull(playerId, "playerId");
        if (profileMutationRepository != null) {
            String normalizedReason = amount <= 0L && reason == null ? "noop:invalid-amount" : reason;
            return applyMutation(ProfileMutationRepository.MutationCommand.addPoints(
                    amount,
                    normalizedReason,
                    rewardDispatchService.replayPolicy() == RewardPolicyService.ReplayPolicy.ONE_TIME
            ), playerId);
        }
        try {
            return withPlayerLock(playerId, () -> {
                LevelProfile current = normalize(loadProfile(playerId));
                if (amount <= 0L) {
                    return noopSnapshot(current, reason == null ? "noop:invalid-amount" : reason);
                }
                long target = safeAdd(current.points(), amount);
                return applyPointsInternal(current, target, reason);
            });
        } catch (StorageUnavailableException ex) {
            throw ex;
        }
    }

    @Override
    public LevelProgressSnapshot removePoints(UUID playerId, long amount, String reason) {
        Objects.requireNonNull(playerId, "playerId");
        if (profileMutationRepository != null) {
            String normalizedReason = amount <= 0L && reason == null ? "noop:invalid-amount" : reason;
            return applyMutation(ProfileMutationRepository.MutationCommand.removePoints(
                    amount,
                    normalizedReason,
                    rewardDispatchService.replayPolicy() == RewardPolicyService.ReplayPolicy.ONE_TIME
            ), playerId);
        }
        try {
            return withPlayerLock(playerId, () -> {
                LevelProfile current = normalize(loadProfile(playerId));
                if (amount <= 0L) {
                    return noopSnapshot(current, reason == null ? "noop:invalid-amount" : reason);
                }
                long target = Math.max(0L, current.points() - amount);
                return applyPointsInternal(current, target, reason);
            });
        } catch (StorageUnavailableException ex) {
            throw ex;
        }
    }

    @Override
    public LevelProgressSnapshot setPoints(UUID playerId, long absolutePoints, String reason) {
        Objects.requireNonNull(playerId, "playerId");
        if (profileMutationRepository != null) {
            return applyMutation(ProfileMutationRepository.MutationCommand.setPoints(
                    absolutePoints,
                    reason,
                    rewardDispatchService.replayPolicy() == RewardPolicyService.ReplayPolicy.ONE_TIME
            ), playerId);
        }
        try {
            return withPlayerLock(playerId, () -> {
                LevelProfile current = normalize(loadProfile(playerId));
                long target = Math.max(0L, absolutePoints);
                return applyPointsInternal(current, target, reason);
            });
        } catch (StorageUnavailableException ex) {
            throw ex;
        }
    }

    @Override
    public LevelProgressSnapshot setLevel(UUID playerId, int level, String reason, boolean recalcPoints) {
        Objects.requireNonNull(playerId, "playerId");
        if (profileMutationRepository != null) {
            return applyMutation(ProfileMutationRepository.MutationCommand.setLevel(
                    level,
                    reason == null ? "set-level" : reason,
                    rewardDispatchService.replayPolicy() == RewardPolicyService.ReplayPolicy.ONE_TIME
            ), playerId);
        }
        try {
            return withPlayerLock(playerId, () -> {
                LevelProfile current = normalize(loadProfile(playerId));
                int safeLevel = Math.max(1, level);
                long targetPoints = levelCurveCalculator.pointsRequiredForLevel(safeLevel);
                return applyPointsInternal(current, targetPoints, reason == null ? "set-level" : reason);
            });
        } catch (StorageUnavailableException ex) {
            throw ex;
        }
    }

    @Override
    public LevelProgressSnapshot recompute(UUID playerId, String reason) {
        Objects.requireNonNull(playerId, "playerId");
        if (profileMutationRepository != null) {
            return applyMutation(ProfileMutationRepository.MutationCommand.recompute(
                    reason == null ? "recompute" : reason,
                    rewardDispatchService.replayPolicy() == RewardPolicyService.ReplayPolicy.ONE_TIME
            ), playerId);
        }
        try {
            return withPlayerLock(playerId, () -> {
                LevelProfile current = normalize(loadProfile(playerId));
                return applyPointsInternal(current, current.points(), reason == null ? "recompute" : reason);
            });
        } catch (StorageUnavailableException ex) {
            throw ex;
        }
    }

    @Override
    public boolean setBossBarEnabled(UUID playerId, boolean enabled) {
        Objects.requireNonNull(playerId, "playerId");
        if (profileMutationRepository != null) {
            applyMutation(ProfileMutationRepository.MutationCommand.setBossBar(enabled, "set-bossbar"), playerId);
            return true;
        }
        try {
            return withPlayerLock(playerId, () -> {
                LevelProfile current = normalize(loadProfile(playerId));
                boolean updated = profileRepository.setBossBarEnabled(playerId, enabled);
                LevelProfile updatedProfile = new LevelProfile(
                        current.playerId(),
                        current.points(),
                        current.level(),
                        current.pointsIntoLevel(),
                        current.pointsToNextLevel(),
                        enabled,
                        current.awardedLevels()
                );
                Runnable action = () -> bossBarFacade.applyProfile(updatedProfile);
                runMainThreadSafe(action);
                return updated;
            });
        } catch (StorageUnavailableException ex) {
            throw ex;
        }
    }

    @Override
    public void registerRewardCallback(String key, RewardCallback callback) {
        rewardDispatchService.registerCallback(key, callback);
    }

    private LevelProgressSnapshot applyMutation(ProfileMutationRepository.MutationCommand command, UUID playerId) {
        try {
            ProfileMutationRepository.MutationResult result = profileMutationRepository.mutatePlayer(
                    playerId,
                    command,
                    levelCurveCalculator,
                    levelStateResolver
            );
            Runnable sideEffects = () -> {
                publishEvents(result.snapshot());
                bossBarFacade.applyProfile(result.afterProfile());
                if (result.snapshot().levelUp()) {
                    for (Integer level : result.levelsToReward()) {
                        rewardDispatchService.dispatchConfiguredReward(result.snapshot().playerId(), level, result.snapshot());
                    }
                }
            };
            runMainThreadSafe(sideEffects);
            return result.snapshot();
        } catch (StorageUnavailableException ex) {
            throw ex;
        }
    }

    private LevelProgressSnapshot applyPointsInternal(LevelProfile current, long targetPoints, String reason) {
        String normalizedReason = normalizeReason(reason);
        LevelStateResolver.ResolvedState resolved = levelStateResolver.resolve(targetPoints);

        rewardPolicyService.replaceAwardedLevels(current.playerId(), current.awardedLevels());
        List<Integer> levelsToReward = resolveLevelsToReward(current.level(), resolved.level(), current.playerId());
        Set<Integer> awardedAfterMutation = new HashSet<>(rewardPolicyService.awardedLevels(current.playerId()));

        LevelProfile updated = new LevelProfile(
                current.playerId(),
                targetPoints,
                resolved.level(),
                resolved.pointsIntoLevel(),
                resolved.pointsToNextLevel(),
                current.bossBarEnabled(),
                awardedAfterMutation
        );
        profileRepository.save(updated);

        LevelProgressSnapshot snapshot = new LevelProgressSnapshot(
                current.playerId(),
                current.points(),
                targetPoints,
                current.level(),
                updated.level(),
                updated.pointsIntoLevel(),
                updated.pointsToNextLevel(),
                resolved.progressPct(),
                normalizedReason
        );

        Runnable sideEffects = () -> {
            publishEvents(snapshot);
            bossBarFacade.applyProfile(updated);
            if (snapshot.levelUp()) {
                for (Integer level : levelsToReward) {
                    rewardDispatchService.dispatchConfiguredReward(snapshot.playerId(), level, snapshot);
                }
            }
        };
        runMainThreadSafe(sideEffects);
        return snapshot;
    }

    private List<Integer> resolveLevelsToReward(int oldLevel, int newLevel, UUID playerId) {
        if (newLevel <= oldLevel) {
            return List.of();
        }
        List<Integer> levels = new ArrayList<>();
        RewardPolicyService.ReplayPolicy replayPolicy = rewardDispatchService.replayPolicy();
        for (int level = oldLevel + 1; level <= newLevel; level++) {
            if (!rewardPolicyService.shouldDispatch(playerId, level, replayPolicy)) {
                continue;
            }
            levels.add(level);
            rewardPolicyService.markAwarded(playerId, level);
        }
        return List.copyOf(levels);
    }

    private LevelProfile loadProfile(UUID playerId) {
        return profileRepository.load(playerId).orElseGet(() -> LevelProfile.empty(playerId));
    }

    private LevelProfile normalize(LevelProfile profile) {
        LevelStateResolver.ResolvedState resolved = levelStateResolver.resolve(profile.points());
        return new LevelProfile(
                profile.playerId(),
                profile.points(),
                resolved.level(),
                resolved.pointsIntoLevel(),
                resolved.pointsToNextLevel(),
                profile.bossBarEnabled(),
                profile.awardedLevels()
        );
    }

    private LevelProgressSnapshot noopSnapshot(LevelProfile profile, String reason) {
        return new LevelProgressSnapshot(
                profile.playerId(),
                profile.points(),
                profile.points(),
                profile.level(),
                profile.level(),
                profile.pointsIntoLevel(),
                profile.pointsToNextLevel(),
                profile.pointsToNextLevel() <= 0L ? 1.0D : (profile.pointsIntoLevel() / (double) profile.pointsToNextLevel()),
                normalizeReason(reason)
        );
    }

    private void publishEvents(LevelProgressSnapshot snapshot) {
        if (!snapshot.levelChanged()) {
            return;
        }

        Bukkit.getPluginManager().callEvent(new LevelChangedEvent(snapshot));
        if (snapshot.levelUp()) {
            Bukkit.getPluginManager().callEvent(new LevelUpEvent(snapshot));
        } else if (snapshot.levelDown()) {
            Bukkit.getPluginManager().callEvent(new LevelDownEvent(snapshot));
        }
    }

    private void runMainThreadSafe(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
            return;
        }
        Bukkit.getScheduler().runTask(plugin, task);
    }

    private String normalizeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return "unspecified";
        }
        return reason;
    }

    private long safeAdd(long left, long right) {
        if (Long.MAX_VALUE - left < right) {
            plugin.getLogger().warning("LevelEXP points overflow protected: clamping to Long.MAX_VALUE");
            return Long.MAX_VALUE;
        }
        return left + right;
    }

    private <T> T withPlayerLock(UUID playerId, Supplier<T> supplier) {
        ReentrantLock lock = locksByPlayer.computeIfAbsent(playerId, ignored -> new ReentrantLock());
        lock.lock();
        try {
            return supplier.get();
        } finally {
            lock.unlock();
        }
    }
}
