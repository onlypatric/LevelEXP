package it.patric.levelexp.command;

import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.core.service.GuiFacade;
import it.patric.levelexp.core.service.MessageService;
import it.patric.levelexp.infrastructure.storage.StorageBackend;
import it.patric.levelexp.infrastructure.storage.StorageRouter;
import it.patric.levelexp.infrastructure.storage.StorageUnavailableException;
import it.patric.levelexp.integration.cluster.ClusterSyncManager;
import it.patric.levelexp.integration.cluster.ClusterSyncStatus;
import it.patric.levelexp.integration.dialog.LevelProfileDialogController;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class LevelExpCommandComponent implements CommandExecutor, TabCompleter {

    private final JavaPlugin plugin;
    private final LevelExpService service;
    private final StorageRouter storageRouter;
    private final GuiFacade guiFacade;
    private final LevelProfileDialogController dialogController;
    private final MessageService messageService;
    private final ClusterSyncManager clusterSyncManager;

    public LevelExpCommandComponent(
            JavaPlugin plugin,
            LevelExpService service,
            StorageRouter storageRouter,
            GuiFacade guiFacade,
            LevelProfileDialogController dialogController,
            MessageService messageService,
            ClusterSyncManager clusterSyncManager
    ) {
        this.plugin = plugin;
        this.service = service;
        this.storageRouter = storageRouter;
        this.guiFacade = guiFacade;
        this.dialogController = dialogController;
        this.messageService = messageService;
        this.clusterSyncManager = clusterSyncManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("levelexp.command")) {
            sender.sendMessage(messageService.get("no-permission"));
            return true;
        }

        if (args.length == 0) {
            if (sender instanceof Player player && plugin.getConfig().getBoolean("gui.open_on_root_command", true)) {
                guiFacade.openProfile(player);
                return true;
            }
            sender.sendMessage("/levelexp <gui|get|add|remove|set|recompute|bossbar|storage|cluster>");
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "gui" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(messageService.get("player-only"));
                    return true;
                }
                guiFacade.openProfile(player);
                return true;
            }
            case "get" -> {
                Player target = resolvePlayer(sender, args, 1);
                if (target == null) {
                    return true;
                }
                LevelProfile profile = service.getProfile(target.getUniqueId());
                sender.sendMessage(messageService.render("profile-line", Map.of(
                        "player", target.getName(),
                        "level", String.valueOf(profile.level()),
                        "points", String.valueOf(profile.points())
                )));
                return true;
            }
            case "add", "remove", "set" -> {
                if (args.length < 3) {
                    sender.sendMessage("/levelexp " + sub + " <player> <amount>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage(messageService.get("player-not-found"));
                    return true;
                }
                long amount;
                try {
                    amount = Long.parseLong(args[2]);
                } catch (NumberFormatException ex) {
                    sender.sendMessage(messageService.get("invalid-number"));
                    return true;
                }

                try {
                    switch (sub) {
                        case "add" -> service.addPoints(target.getUniqueId(), amount, "cmd:add");
                        case "remove" -> service.removePoints(target.getUniqueId(), amount, "cmd:remove");
                        default -> service.setPoints(target.getUniqueId(), amount, "cmd:set");
                    }
                    sender.sendMessage(messageService.get("operation-done"));
                } catch (StorageUnavailableException ex) {
                    sender.sendMessage(messageService.render("storage-unavailable", Map.of("backend", ex.backendId())));
                }
                return true;
            }
            case "recompute" -> {
                Player target = resolvePlayer(sender, args, 1);
                if (target == null) {
                    return true;
                }
                try {
                    service.recompute(target.getUniqueId(), "cmd:recompute");
                    sender.sendMessage(messageService.get("recompute-done"));
                } catch (StorageUnavailableException ex) {
                    sender.sendMessage(messageService.render("storage-unavailable", Map.of("backend", ex.backendId())));
                }
                return true;
            }
            case "bossbar" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(messageService.get("player-only"));
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage("/levelexp bossbar <on|off|dialog>");
                    return true;
                }
                if ("dialog".equalsIgnoreCase(args[1])) {
                    LevelProfileDialogController.OpenResult result = dialogController.openBossbarToggleDialog(player);
                    if (result == LevelProfileDialogController.OpenResult.DIALOG_UNAVAILABLE
                            || result == LevelProfileDialogController.OpenResult.DIALOG_DISABLED
                            || result == LevelProfileDialogController.OpenResult.SERVICE_UNAVAILABLE) {
                        sender.sendMessage(messageService.get("dialog-unavailable"));
                    } else if (result == LevelProfileDialogController.OpenResult.OPEN_FAILED) {
                        sender.sendMessage(messageService.render(
                                "gui-open-failed",
                                Map.of("reason", result.name().toLowerCase(Locale.ROOT))
                        ));
                    }
                    return true;
                }
                boolean enabled = "on".equalsIgnoreCase(args[1]);
                try {
                    service.setBossBarEnabled(player.getUniqueId(), enabled);
                    sender.sendMessage(messageService.render(
                            "bossbar-toggled",
                            Map.of("enabled", enabled ? "on" : "off")
                    ));
                } catch (StorageUnavailableException ex) {
                    sender.sendMessage(messageService.render("storage-unavailable", Map.of("backend", ex.backendId())));
                }
                return true;
            }
            case "storage" -> {
                return handleStorageCommand(sender, args);
            }
            case "cluster" -> {
                return handleClusterCommand(sender, args);
            }
            default -> {
                sender.sendMessage("Subcomando sconosciuto.");
                return true;
            }
        }
    }

    private boolean handleStorageCommand(CommandSender sender, String[] args) {
        if (!sender.hasPermission("levelexp.admin")) {
            sender.sendMessage(messageService.get("no-permission"));
            return true;
        }
        if (args.length < 3 || !"switch".equalsIgnoreCase(args[1])) {
            sender.sendMessage("/levelexp storage switch <mysql|sqlite>");
            return true;
        }

        StorageBackend backend = StorageBackend.fromId(args[2]).orElse(null);
        if (backend == null) {
            sender.sendMessage(messageService.get("storage-switch-invalid-target"));
            return true;
        }

        sender.sendMessage(messageService.render("storage-switch-start", Map.of("backend", backend.id())));
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            StorageRouter.SwitchResult result = storageRouter.switchTo(backend);
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!result.success()) {
                    sender.sendMessage(messageService.render("storage-switch-failure", Map.of("reason", result.reason())));
                    return;
                }
                if (result.alreadyActive()) {
                    sender.sendMessage(messageService.render("storage-switch-already-active", Map.of("backend", result.backend())));
                    return;
                }
                sender.sendMessage(messageService.render("storage-switch-success", Map.of(
                        "backend", result.backend(),
                        "count", String.valueOf(result.migratedProfiles())
                )));
                clusterSyncManager.onStorageBackendChanged();
            });
        });
        return true;
    }

    private boolean handleClusterCommand(CommandSender sender, String[] args) {
        if (!sender.hasPermission("levelexp.admin")) {
            sender.sendMessage(messageService.get("no-permission"));
            return true;
        }
        if (args.length < 2) {
            sender.sendMessage("/levelexp cluster <status|resync>");
            return true;
        }
        if ("status".equalsIgnoreCase(args[1])) {
            ClusterSyncStatus status = clusterSyncManager.status();
            sender.sendMessage(messageService.render("cluster-status-line", Map.of(
                    "mode", status.mode(),
                    "backend", status.backend(),
                    "node", status.nodeId(),
                    "last_seen", String.valueOf(status.lastSeenChangeId()),
                    "lag_ms", String.valueOf(status.lagMs()),
                    "batch", String.valueOf(status.lastBatchSize()),
                    "reconcile", String.valueOf(status.lastReconcileCount())
            )));
            return true;
        }
        if ("resync".equalsIgnoreCase(args[1])) {
            Player target = resolvePlayer(sender, args, 2);
            if (target == null) {
                return true;
            }
            boolean ok = clusterSyncManager.resyncPlayer(target.getUniqueId());
            sender.sendMessage(ok
                    ? messageService.render("cluster-resync-ok", Map.of("player", target.getName()))
                    : messageService.render("cluster-resync-failed", Map.of("player", target.getName())));
            return true;
        }
        sender.sendMessage("/levelexp cluster <status|resync>");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return List.of("gui", "get", "add", "remove", "set", "recompute", "bossbar", "storage", "cluster");
        }
        if (args.length == 2
                && !"bossbar".equalsIgnoreCase(args[0])
                && !"storage".equalsIgnoreCase(args[0])
                && !"gui".equalsIgnoreCase(args[0])
                && !"cluster".equalsIgnoreCase(args[0])) {
            List<String> out = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                out.add(player.getName());
            }
            return out;
        }
        if (args.length == 2 && "bossbar".equalsIgnoreCase(args[0])) {
            return List.of("on", "off", "dialog");
        }
        if (args.length == 2 && "storage".equalsIgnoreCase(args[0])) {
            return List.of("switch");
        }
        if (args.length == 3 && "storage".equalsIgnoreCase(args[0]) && "switch".equalsIgnoreCase(args[1])) {
            return List.of("mysql", "sqlite");
        }
        if (args.length == 2 && "cluster".equalsIgnoreCase(args[0])) {
            return List.of("status", "resync");
        }
        if (args.length == 3 && "cluster".equalsIgnoreCase(args[0]) && "resync".equalsIgnoreCase(args[1])) {
            List<String> out = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                out.add(player.getName());
            }
            return out;
        }
        return List.of();
    }

    private Player resolvePlayer(CommandSender sender, String[] args, int idx) {
        if (args.length > idx) {
            Player target = Bukkit.getPlayerExact(args[idx]);
            if (target == null) {
                sender.sendMessage(messageService.get("player-not-found"));
            }
            return target;
        }
        if (sender instanceof Player player) {
            return player;
        }
        sender.sendMessage(messageService.get("player-only"));
        return null;
    }
}
