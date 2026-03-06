package it.patric.levelexp.core.service;

import it.patric.levelexp.api.model.LevelProgressSnapshot;
import it.patric.levelexp.api.reward.RewardCallback;
import it.patric.levelexp.core.domain.RewardPolicyService;
import it.patric.levelexp.core.model.RewardDefinition;
import it.patric.levelexp.infrastructure.reward.ConsoleCommandRewardExecutor;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class RewardDispatchService {

    private final JavaPlugin plugin;
    private final ConsoleCommandRewardExecutor commandExecutor;
    private final Map<Integer, RewardDefinition> rewardsByLevel = new ConcurrentHashMap<>();
    private final Map<String, RewardCallback> callbacksByKey = new ConcurrentHashMap<>();
    private volatile RewardPolicyService.ReplayPolicy replayPolicy = RewardPolicyService.ReplayPolicy.ONE_TIME;

    public RewardDispatchService(JavaPlugin plugin, ConsoleCommandRewardExecutor commandExecutor) {
        this.plugin = plugin;
        this.commandExecutor = commandExecutor;
    }

    public void configure(Map<Integer, RewardDefinition> definitions, RewardPolicyService.ReplayPolicy replayPolicy) {
        rewardsByLevel.clear();
        if (definitions != null) {
            rewardsByLevel.putAll(definitions);
        }
        this.replayPolicy = replayPolicy == null ? RewardPolicyService.ReplayPolicy.ONE_TIME : replayPolicy;
    }

    public RewardPolicyService.ReplayPolicy replayPolicy() {
        return replayPolicy;
    }

    public void registerCallback(String key, RewardCallback callback) {
        if (key == null || key.isBlank() || callback == null) {
            return;
        }
        callbacksByKey.put(key, callback);
    }

    public void dispatchConfiguredReward(UUID playerId, int level, LevelProgressSnapshot snapshot) {
        if (playerId == null || level <= 0) {
            return;
        }

        RewardDefinition definition = rewardsByLevel.get(level);
        if (definition == null) {
            return;
        }

        Player onlinePlayer = Bukkit.getPlayer(playerId);
        if (onlinePlayer != null && onlinePlayer.isOnline() && !definition.commands().isEmpty()) {
            commandExecutor.execute(onlinePlayer, level, definition.commands());
        }

        for (String callbackKey : definition.callbackKeys()) {
            RewardCallback callback = callbacksByKey.get(callbackKey);
            if (callback == null) {
                plugin.getLogger().warning(
                        "Reward callback '" + callbackKey + "' not registered for level " + level + ", skipping."
                );
                continue;
            }
            try {
                callback.onReward(playerId, level, snapshot);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning(
                        "Reward callback '" + callbackKey + "' failed for player=" + playerId + " level=" + level + ": "
                                + ex.getMessage()
                );
            }
        }
    }
}
