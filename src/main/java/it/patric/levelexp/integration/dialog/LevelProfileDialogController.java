package it.patric.levelexp.integration.dialog;

import dev.patric.commonlib.api.capability.CapabilityRegistry;
import dev.patric.commonlib.api.capability.StandardCapabilities;
import dev.patric.commonlib.api.dialog.BooleanInputSpec;
import dev.patric.commonlib.api.dialog.CustomActionSpec;
import dev.patric.commonlib.api.dialog.DialogAfterAction;
import dev.patric.commonlib.api.dialog.DialogBaseSpec;
import dev.patric.commonlib.api.dialog.DialogButtonSpec;
import dev.patric.commonlib.api.dialog.DialogCallbacks;
import dev.patric.commonlib.api.dialog.DialogOpenRequest;
import dev.patric.commonlib.api.dialog.DialogService;
import dev.patric.commonlib.api.dialog.DialogSubmission;
import dev.patric.commonlib.api.dialog.DialogTemplate;
import dev.patric.commonlib.api.dialog.DialogTemplateRegistry;
import dev.patric.commonlib.api.dialog.NoticeTypeSpec;
import dev.patric.commonlib.api.dialog.PlainMessageBodySpec;
import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.core.service.MessageService;
import it.patric.levelexp.infrastructure.storage.StorageUnavailableException;
import it.patric.levelexp.integration.gui.LevelProfileGuiController;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class LevelProfileDialogController {

    private static final String TEMPLATE_KEY = "levelexp.dialog.bossbar.toggle";
    private static final String INPUT_KEY = "bossbar_enabled";

    public enum OpenResult {
        OPENED,
        DIALOG_DISABLED,
        SERVICE_UNAVAILABLE,
        DIALOG_UNAVAILABLE,
        OPEN_FAILED
    }

    private final JavaPlugin plugin;
    private final LevelExpService levelExpService;
    private final MessageService messageService;
    private final LevelProfileGuiController guiController;

    private volatile DialogService dialogService;
    private volatile DialogTemplateRegistry templateRegistry;
    private volatile CapabilityRegistry capabilityRegistry;

    public LevelProfileDialogController(
            JavaPlugin plugin,
            LevelExpService levelExpService,
            MessageService messageService,
            LevelProfileGuiController guiController
    ) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.levelExpService = Objects.requireNonNull(levelExpService, "levelExpService");
        this.messageService = Objects.requireNonNull(messageService, "messageService");
        this.guiController = Objects.requireNonNull(guiController, "guiController");
    }

    public void bind(
            DialogService dialogService,
            DialogTemplateRegistry templateRegistry,
            CapabilityRegistry capabilityRegistry
    ) {
        this.dialogService = Objects.requireNonNull(dialogService, "dialogService");
        this.templateRegistry = Objects.requireNonNull(templateRegistry, "templateRegistry");
        this.capabilityRegistry = Objects.requireNonNull(capabilityRegistry, "capabilityRegistry");
    }

    public void registerTemplates() {
        DialogTemplateRegistry registry = this.templateRegistry;
        if (registry == null) {
            return;
        }
        registry.register(createTemplate(false));
    }

    public OpenResult openBossbarToggleDialog(Player player) {
        if (player == null) {
            return OpenResult.OPEN_FAILED;
        }
        if (!plugin.getConfig().getBoolean("gui.dialog_enabled", true)) {
            return OpenResult.DIALOG_DISABLED;
        }
        if (dialogService == null || templateRegistry == null || capabilityRegistry == null) {
            return OpenResult.SERVICE_UNAVAILABLE;
        }
        if (!capabilityRegistry.isAvailable(StandardCapabilities.DIALOG)) {
            return OpenResult.DIALOG_UNAVAILABLE;
        }

        try {
            LevelProfile profile = levelExpService.getProfile(player.getUniqueId());
            DialogTemplate template = createTemplate(profile.bossBarEnabled());
            templateRegistry.register(template);

            dialogService.open(new DialogOpenRequest(
                    player.getUniqueId(),
                    template,
                    200L,
                    Locale.ENGLISH,
                    Map.of(
                            "player", player.getName(),
                            "bossbar_enabled", String.valueOf(profile.bossBarEnabled())
                    ),
                    new DialogCallbacks() {
                        @Override
                        public void onSubmit(dev.patric.commonlib.api.dialog.DialogSession session, DialogSubmission submission) {
                            boolean enabled = submission.response()
                                    .bool(INPUT_KEY)
                                    .orElse(profile.bossBarEnabled());
                            try {
                                levelExpService.setBossBarEnabled(player.getUniqueId(), enabled);
                                player.sendMessage(messageService.render(
                                        "bossbar-toggled",
                                        Map.of("enabled", enabled ? "on" : "off")
                                ));
                            } catch (StorageUnavailableException ex) {
                                player.sendMessage(messageService.render(
                                        "storage-unavailable",
                                        Map.of("backend", ex.backendId())
                                ));
                            }

                            plugin.getServer().getScheduler().runTask(plugin, () -> {
                                guiController.reopenIfOnline(player.getUniqueId());
                                guiController.refreshSessionState(player.getUniqueId());
                            });
                        }
                    }
            ));
            return OpenResult.OPENED;
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("LevelEXP dialog open failed: " + ex.getMessage());
            return OpenResult.OPEN_FAILED;
        }
    }

    private DialogTemplate createTemplate(boolean initialValue) {
        return new DialogTemplate(
                TEMPLATE_KEY,
                new DialogBaseSpec(
                        Component.text("LevelEXP Bossbar"),
                        null,
                        true,
                        false,
                        DialogAfterAction.WAIT_FOR_RESPONSE,
                        List.of(new PlainMessageBodySpec(Component.text("Seleziona lo stato della bossbar personale."), 220)),
                        List.of(new BooleanInputSpec(
                                INPUT_KEY,
                                Component.text("Bossbar attiva"),
                                initialValue,
                                "true",
                                "false"
                        ))
                ),
                new NoticeTypeSpec(new DialogButtonSpec(
                        Component.text("Conferma"),
                        null,
                        120,
                        new CustomActionSpec("submit", Map.of())
                )),
                Map.of()
        );
    }

}
