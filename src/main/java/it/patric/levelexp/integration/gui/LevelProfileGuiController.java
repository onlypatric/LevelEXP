package it.patric.levelexp.integration.gui;

import dev.patric.commonlib.api.capability.CapabilityRegistry;
import dev.patric.commonlib.api.capability.StandardCapabilities;
import dev.patric.commonlib.api.gui.CloseGuiAction;
import dev.patric.commonlib.api.gui.GuiDefinition;
import dev.patric.commonlib.api.gui.GuiDsl;
import dev.patric.commonlib.api.gui.GuiItemView;
import dev.patric.commonlib.api.gui.GuiOpenOptions;
import dev.patric.commonlib.api.gui.GuiSession;
import dev.patric.commonlib.api.gui.GuiSessionService;
import dev.patric.commonlib.api.gui.GuiState;
import dev.patric.commonlib.api.gui.RunCommandAction;
import dev.patric.commonlib.api.gui.SlotInteractionPolicy;
import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.model.LevelProfile;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class LevelProfileGuiController {

    public enum OpenResult {
        OPENED,
        GUI_DISABLED,
        SERVICE_UNAVAILABLE,
        GUI_UNAVAILABLE,
        OPEN_FAILED
    }

    private final JavaPlugin plugin;
    private final LevelExpService levelExpService;
    private final Map<UUID, UUID> sessionByPlayer = new ConcurrentHashMap<>();

    private volatile GuiSessionService guiSessionService;
    private volatile CapabilityRegistry capabilityRegistry;

    public LevelProfileGuiController(JavaPlugin plugin, LevelExpService levelExpService) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.levelExpService = Objects.requireNonNull(levelExpService, "levelExpService");
    }

    public void bind(GuiSessionService guiSessionService, CapabilityRegistry capabilityRegistry) {
        this.guiSessionService = Objects.requireNonNull(guiSessionService, "guiSessionService");
        this.capabilityRegistry = Objects.requireNonNull(capabilityRegistry, "capabilityRegistry");
    }

    public OpenResult open(Player player) {
        if (player == null) {
            return OpenResult.OPEN_FAILED;
        }

        if (!plugin.getConfig().getBoolean("gui.enabled", true)) {
            return OpenResult.GUI_DISABLED;
        }

        if (guiSessionService == null || capabilityRegistry == null) {
            return OpenResult.SERVICE_UNAVAILABLE;
        }
        if (!capabilityRegistry.isAvailable(StandardCapabilities.GUI)) {
            return OpenResult.GUI_UNAVAILABLE;
        }

        try {
            LevelProfile profile = levelExpService.getProfile(player.getUniqueId());
            GuiDefinition definition = buildDefinition(profile);
            GuiOpenOptions options = new GuiOpenOptions(
                    0L,
                    true,
                    true,
                    Locale.ENGLISH,
                    profileState(profile)
            );

            GuiSession session = guiSessionService.open(definition, player.getUniqueId(), options);
            sessionByPlayer.put(player.getUniqueId(), session.sessionId());
            updateState(session.sessionId(), session.state().revision(), profileState(profile));
            return OpenResult.OPENED;
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("LevelEXP GUI open failed: " + ex.getMessage());
            return OpenResult.OPEN_FAILED;
        }
    }

    public void reopenIfOnline(UUID playerId) {
        Player player = plugin.getServer().getPlayer(playerId);
        if (player == null || !player.isOnline()) {
            return;
        }
        open(player);
    }

    public void refreshSessionState(UUID playerId) {
        if (guiSessionService == null) {
            return;
        }
        UUID sessionId = sessionByPlayer.get(playerId);
        if (sessionId == null) {
            return;
        }

        guiSessionService.find(sessionId).ifPresent(session -> {
            LevelProfile profile = levelExpService.getProfile(playerId);
            updateState(session.sessionId(), session.state().revision(), profileState(profile));
        });
    }

    public boolean hasTrackedSession(UUID playerId) {
        return sessionByPlayer.containsKey(playerId);
    }

    private void updateState(UUID sessionId, long currentRevision, Map<String, String> state) {
        if (guiSessionService == null) {
            return;
        }
        guiSessionService.update(sessionId, GuiState.withData(currentRevision + 1L, state), currentRevision);
    }

    private GuiDefinition buildDefinition(LevelProfile profile) {
        String title = color(plugin.getConfig().getString("gui.title", "LevelEXP - Profilo"));
        return GuiDsl.chest("levelexp.profile", 3)
                .title(title)
                .slot(10, slot -> slot
                        .item(new GuiItemView("EXPERIENCE_BOTTLE", color("&bProfilo"), List.of(
                                color("&7Livello: &f" + profile.level()),
                                color("&7Punti: &f" + profile.points())
                        )))
                        .interaction(SlotInteractionPolicy.LOCKED))
                .slot(12, slot -> slot
                        .item(new GuiItemView("NETHER_STAR", color("&aProgressione"), List.of(
                                color("&7Into: &f" + profile.pointsIntoLevel()),
                                color("&7To Next: &f" + profile.pointsToNextLevel()),
                                color("&7Pct: &f" + formatPct(profile))
                        )))
                        .interaction(SlotInteractionPolicy.LOCKED))
                .button(14, new GuiItemView("BEACON", color("&eBossbar"), List.of(
                        color("&7Stato attuale: " + (profile.bossBarEnabled() ? "&aON" : "&cOFF")),
                        color("&8Click: apri dialog conferma")
                )), List.of(new RunCommandAction("levelexp bossbar dialog", false)))
                .button(16, new GuiItemView("CLOCK", color("&bRefresh"), List.of(
                        color("&7Ricarica dati profilo")
                )), List.of(new RunCommandAction("levelexp gui", false)))
                .slot(22, slot -> slot
                        .item(GuiItemView.of("BARRIER", color("&cChiudi")))
                        .interaction(SlotInteractionPolicy.BUTTON_ONLY)
                        .action(new CloseGuiAction(dev.patric.commonlib.api.gui.GuiCloseReason.USER_CLOSE)))
                .build();
    }

    private Map<String, String> profileState(LevelProfile profile) {
        double ratio = profile.pointsToNextLevel() <= 0L
                ? 1.0D
                : Math.max(0.0D, Math.min(1.0D, profile.pointsIntoLevel() / (double) profile.pointsToNextLevel()));
        return Map.of(
                "profile.level", String.valueOf(profile.level()),
                "profile.points", String.valueOf(profile.points()),
                "profile.points_into_level", String.valueOf(profile.pointsIntoLevel()),
                "profile.points_to_next_level", String.valueOf(profile.pointsToNextLevel()),
                "profile.progress_pct", String.format(Locale.US, "%.2f", ratio * 100.0D),
                "profile.bossbar_enabled", String.valueOf(profile.bossBarEnabled())
        );
    }

    private String formatPct(LevelProfile profile) {
        double ratio = profile.pointsToNextLevel() <= 0L
                ? 1.0D
                : Math.max(0.0D, Math.min(1.0D, profile.pointsIntoLevel() / (double) profile.pointsToNextLevel()));
        return String.format(Locale.US, "%.2f%%", ratio * 100.0D);
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }
}
