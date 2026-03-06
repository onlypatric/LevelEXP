package it.patric.levelexp.core.config;

import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.core.domain.RewardPolicyService;
import java.io.File;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RewardsConfigLoaderTest {

    private LevelExpPlugin plugin;
    private File rewardsFile;

    @BeforeEach
    void setup() {
        MockBukkit.mock();
        plugin = MockBukkit.load(LevelExpPlugin.class);
        rewardsFile = new File(plugin.getDataFolder(), "rewards.yml");
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void shouldFallbackToOneTimeForInvalidReplayPolicy() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("replay_policy", "invalid-policy");
        yaml.save(rewardsFile);

        RewardsConfigLoader.RewardsConfig config = new RewardsConfigLoader(plugin).load();
        assertEquals(RewardPolicyService.ReplayPolicy.ONE_TIME, config.replayPolicy());
        assertTrue(config.rewardsByLevel().isEmpty());
    }

    @Test
    void shouldParseRewardsAndTrimEntries() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("replay_policy", "always");
        yaml.set("rewards.2.commands", java.util.List.of("  give {player} stone 1 ", "", "say hi"));
        yaml.set("rewards.2.callbacks", java.util.List.of(" cb-one ", " ", "cb-two"));
        yaml.set("rewards.bad.commands", java.util.List.of("nope"));
        yaml.set("rewards.-1.commands", java.util.List.of("nope"));
        yaml.save(rewardsFile);

        RewardsConfigLoader.RewardsConfig config = new RewardsConfigLoader(plugin).load();
        assertEquals(RewardPolicyService.ReplayPolicy.ALWAYS, config.replayPolicy());
        assertEquals(1, config.rewardsByLevel().size());
        assertEquals(2, config.rewardsByLevel().get(2).commands().size());
        assertEquals(2, config.rewardsByLevel().get(2).callbackKeys().size());
    }
}
