package it.patric.levelexp.core.config;

import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import java.io.File;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevelsConfigLoaderTest {

    private LevelExpPlugin plugin;
    private File levelsFile;

    @BeforeEach
    void setup() {
        MockBukkit.mock();
        plugin = MockBukkit.load(LevelExpPlugin.class);
        levelsFile = new File(plugin.getDataFolder(), "levels.yml");
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void shouldReturnEmptyMapWhenSectionMissing() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("note", "no-levels");
        yaml.save(levelsFile);

        LevelsConfigLoader loader = new LevelsConfigLoader(plugin);
        Map<Integer, Long> out = loader.loadValidatedOverrides(new LevelCurveCalculator(100L, 1.2D));
        assertTrue(out.isEmpty());
    }

    @Test
    void shouldLoadOnlyValidAndMonotonicOverrides() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("levels.2", 150L);
        yaml.set("levels.3", "abc");
        yaml.set("levels.4", 90L);
        yaml.set("levels.5", 700L);
        yaml.set("levels.x", 100L);
        yaml.set("levels.1", 50L);
        yaml.save(levelsFile);

        LevelsConfigLoader loader = new LevelsConfigLoader(plugin);
        Map<Integer, Long> out = loader.loadValidatedOverrides(new LevelCurveCalculator(100L, 1.2D));

        assertEquals(2, out.size());
        assertEquals(150L, out.get(2));
        assertEquals(700L, out.get(5));
    }
}
