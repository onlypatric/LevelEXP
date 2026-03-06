package it.patric.levelexp.integration.vanilla;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VanillaReasonBuilderTest {

    private final VanillaReasonBuilder builder = new VanillaReasonBuilder();

    @Test
    void shouldBuildExtendedReasonsWithSanitization() {
        assertEquals("hook:kill:zombie", builder.build("kill", "ZOMBIE"));
        assertEquals("hook:block_break:stone_bricks", builder.build("block_break", "STONE BRICKS"));
        assertEquals("hook:fishing:caught_fish", builder.build("fishing", "caught fish"));
        assertEquals("hook:smelting:iron_ingot", builder.build("smelting", "IRON_INGOT"));
        assertEquals("hook:crafting:diamond_pickaxe", builder.build("crafting", "DIAMOND_PICKAXE"));
    }

    @Test
    void shouldFallbackToUnknownSubtype() {
        assertEquals("hook:kill:unknown", builder.build("kill", null));
        assertEquals("hook:kill:unknown", builder.build("kill", "  "));
        assertEquals("hook:kill:unknown", builder.build("kill", "!!!"));
    }
}
