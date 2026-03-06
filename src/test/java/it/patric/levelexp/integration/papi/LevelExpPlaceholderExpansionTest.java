package it.patric.levelexp.integration.papi;

import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.api.LevelExpService;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevelExpPlaceholderExpansionTest {

    private ServerMock server;
    private LevelExpPlugin plugin;
    private LevelExpService levelExpService;
    private LevelExpPlaceholderExpansion expansion;

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(LevelExpPlugin.class);
        levelExpService = plugin.serviceRegistry().levelExpService();
        expansion = new LevelExpPlaceholderExpansion(
                plugin,
                levelExpService,
                plugin.serviceRegistry().messageService()
        );
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void shouldResolveExtendedProgressPlaceholders() {
        Player player = server.addPlayer();
        UUID playerId = player.getUniqueId();
        levelExpService.setPoints(playerId, 245L, "test");

        String pointsInto = expansion.onRequest(player, "points_into_level");
        String pointsToNext = expansion.onRequest(player, "points_to_next_level");
        String ratio = expansion.onRequest(player, "progress_ratio");
        String bar = expansion.onRequest(player, "progress_bar");

        assertNotNull(pointsInto);
        assertNotNull(pointsToNext);
        assertNotNull(ratio);
        assertNotNull(bar);
        assertTrue(Double.parseDouble(ratio) >= 0.0D);
        assertTrue(Double.parseDouble(ratio) <= 1.0D);
        assertTrue(bar.length() >= 10);
    }
}
