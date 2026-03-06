package it.patric.levelexp.integration.uaa;

import org.bukkit.entity.Player;

final class NoOpAdvancementService implements AdvancementService {

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public void grantLevel(Player player, int level, String key, String title, String frame, String iconMaterial) {
        // no-op fallback when provider is missing/disabled.
    }
}
