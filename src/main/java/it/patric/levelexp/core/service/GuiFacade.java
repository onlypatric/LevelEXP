package it.patric.levelexp.core.service;

import dev.patric.commonlib.api.capability.CapabilityRegistry;
import dev.patric.commonlib.api.gui.GuiSessionService;
import it.patric.levelexp.integration.gui.LevelProfileGuiController;
import java.util.Map;
import org.bukkit.entity.Player;

public class GuiFacade {

    private final MessageService messageService;
    private final LevelProfileGuiController guiController;

    public GuiFacade(MessageService messageService, LevelProfileGuiController guiController) {
        this.messageService = messageService;
        this.guiController = guiController;
    }

    public void bind(GuiSessionService guiSessionService, CapabilityRegistry capabilityRegistry) {
        guiController.bind(guiSessionService, capabilityRegistry);
    }

    public boolean openProfile(Player player) {
        if (player == null) {
            return false;
        }
        LevelProfileGuiController.OpenResult result = guiController.open(player);
        if (result == LevelProfileGuiController.OpenResult.OPENED) {
            return true;
        }

        if (result == LevelProfileGuiController.OpenResult.GUI_DISABLED
                || result == LevelProfileGuiController.OpenResult.GUI_UNAVAILABLE
                || result == LevelProfileGuiController.OpenResult.SERVICE_UNAVAILABLE) {
            player.sendMessage(messageService.get("gui-unavailable"));
            return false;
        }

        player.sendMessage(messageService.render(
                "gui-open-failed",
                Map.of("reason", result.name().toLowerCase(java.util.Locale.ROOT))
        ));
        return false;
    }

    public void refreshIfOpen(Player player) {
        if (player == null) {
            return;
        }
        guiController.refreshSessionState(player.getUniqueId());
    }

    public void refreshIfOpen(java.util.UUID playerId) {
        if (playerId == null) {
            return;
        }
        guiController.refreshSessionState(playerId);
    }
}
