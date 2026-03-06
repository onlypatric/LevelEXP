package it.patric.levelexp.integration.progression;

import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProgressionConfigLoaderTest {

    @Test
    void shouldLoadPresetAndSources() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("progression.enabled", true);
        config.set("progression.active_preset", "grind_slow");
        config.set("progression.presets.grind_slow.global.global_multiplier", 0.35);
        config.set("progression.presets.grind_slow.global.anti_spam.enabled", true);
        config.set("progression.presets.grind_slow.sources.mob.passive_kill.enabled", true);
        config.set("progression.presets.grind_slow.sources.mob.passive_kill.base_points", 2);
        config.set("progression.presets.grind_slow.sources.mob.passive_kill.backoff_start_level", 25);
        config.set("progression.presets.grind_slow.sources.mob.passive_kill.hard_cap_level", 50);

        ProgressionConfigModel model = new ProgressionConfigLoader(Logger.getAnonymousLogger()).parse(config);

        assertTrue(model.enabled());
        assertEquals("grind_slow", model.activePreset());
        assertEquals(0.35D, model.global().globalMultiplier());
        assertEquals(2L, model.source("mob.passive_kill").basePoints());
    }

    @Test
    void shouldDisableWhenPresetMissing() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("progression.enabled", true);
        config.set("progression.active_preset", "missing");

        ProgressionConfigModel model = new ProgressionConfigLoader(Logger.getAnonymousLogger()).parse(config);

        assertFalse(model.enabled());
        assertTrue(model.sources().isEmpty());
    }
}
