package it.patric.levelexp.integration.uaa;

import org.bukkit.entity.Player;

interface AdvancementService {

    boolean available();

    void grantLevel(Player player, int level, String key, String title, String frame, String iconMaterial);
}
