package it.patric.levelexp.integration.vanilla;

import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VanillaHookConfigLoaderTest {

    @Test
    void shouldApplyPresetAndOverridePerEvent() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("hooks.vanilla.enabled", true);
        config.set("hooks.vanilla.preset", "grind");
        config.set("hooks.vanilla.events.block_break.weight", 9);
        config.set("hooks.vanilla.events.crafting.cooldown_ms", 1500);
        config.set("hooks.vanilla.anti_spam.enabled", true);

        VanillaHookConfigModel model = new VanillaHookConfigLoader(Logger.getAnonymousLogger()).load(config);

        assertEquals("grind", model.preset());
        assertEquals(14L, model.event("kill").weight());
        assertEquals(9L, model.event("block_break").weight());
        assertEquals(1500L, model.event("crafting").cooldownMs());
        assertTrue(model.antiSpam().enabled());
    }

    @Test
    void shouldFallbackToDefaultsWhenInvalidValues() {
        YamlConfiguration config = new YamlConfiguration();
        config.set("hooks.vanilla.preset", "invalid-preset");
        config.set("hooks.vanilla.events.kill.weight", -5);
        config.set("hooks.vanilla.events.kill.cooldown_ms", -2);
        config.set("hooks.vanilla.events.kill.bucket_capacity", -1);
        config.set("hooks.vanilla.events.kill.bucket_refill_per_sec", -1);
        config.set("hooks.vanilla.events.kill.bucket_cost", 0);
        config.set("hooks.vanilla.anti_spam.soft_cap_points_per_min", 200);
        config.set("hooks.vanilla.anti_spam.hard_cap_points_per_min", 100);

        VanillaHookConfigModel model = new VanillaHookConfigLoader(Logger.getAnonymousLogger()).load(config);

        assertEquals("balanced", model.preset());
        assertEquals(10L, model.event("kill").weight());
        assertEquals(1500L, model.event("kill").cooldownMs());
        assertEquals(6D, model.event("kill").bucketCapacity());
        assertEquals(0.7D, model.event("kill").bucketRefillPerSec());
        assertEquals(1D, model.event("kill").bucketCost());
        assertEquals(120L, model.antiSpam().softCapPointsPerMin());
        assertEquals(180L, model.antiSpam().hardCapPointsPerMin());
    }
}
