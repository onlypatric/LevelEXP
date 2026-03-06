package it.patric.levelexp.core.service;

import dev.patric.commonlib.api.capability.CapabilityRegistry;
import dev.patric.commonlib.api.capability.StandardCapabilities;
import dev.patric.commonlib.api.hud.BossBarOpenRequest;
import dev.patric.commonlib.api.hud.BossBarService;
import dev.patric.commonlib.api.hud.BossBarSession;
import dev.patric.commonlib.api.hud.BossBarState;
import dev.patric.commonlib.api.hud.BossBarUpdateResult;
import dev.patric.commonlib.api.hud.HudAudienceCloseReason;
import dev.patric.commonlib.api.hud.HudBarColor;
import dev.patric.commonlib.api.hud.HudBarStyle;
import it.patric.levelexp.api.model.LevelProfile;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public class BossBarFacade {

    private static final String BAR_KEY = "levelexp.progress";

    private final JavaPlugin plugin;
    private final MessageService messageService;
    private final Map<UUID, UUID> barIdsByPlayer = new ConcurrentHashMap<>();

    private volatile BossBarService bossBarService;
    private volatile CapabilityRegistry capabilityRegistry;
    private volatile BukkitTask reconcileTask;

    public BossBarFacade(JavaPlugin plugin, MessageService messageService) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.messageService = Objects.requireNonNull(messageService, "messageService");
    }

    public void bind(BossBarService bossBarService, CapabilityRegistry capabilityRegistry) {
        this.bossBarService = Objects.requireNonNull(bossBarService, "bossBarService");
        this.capabilityRegistry = Objects.requireNonNull(capabilityRegistry, "capabilityRegistry");
    }

    public void startReconcile(
            int refreshTicks,
            Supplier<Collection<? extends Player>> onlinePlayers,
            Function<UUID, LevelProfile> profileProvider
    ) {
        stopReconcile();
        int safeTicks = Math.max(1, refreshTicks);
        this.reconcileTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!isBossBarAvailable()) {
                return;
            }
            try {
                for (Player player : onlinePlayers.get()) {
                    if (player == null || !player.isOnline()) {
                        continue;
                    }
                    LevelProfile profile = profileProvider.apply(player.getUniqueId());
                    applyProfile(profile);
                }
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("LevelEXP bossbar reconcile failed: " + ex.getMessage());
            }
        }, safeTicks, safeTicks);
    }

    public void stopReconcile() {
        BukkitTask current = this.reconcileTask;
        if (current != null) {
            current.cancel();
            this.reconcileTask = null;
        }
    }

    public void stop() {
        stopReconcile();
        BossBarService service = this.bossBarService;
        if (service != null) {
            service.closeAll(HudAudienceCloseReason.PLUGIN_DISABLE);
        }
        barIdsByPlayer.clear();
    }

    public boolean setVisible(UUID playerId, boolean visible) {
        LevelProfile profile = new LevelProfile(playerId, 0L, 1, 0L, 0L, visible, java.util.Set.of());
        applyProfile(profile);
        return true;
    }

    public void applyProfile(LevelProfile profile) {
        if (profile == null || !isBossBarAvailable()) {
            return;
        }

        BossBarService service = this.bossBarService;
        if (service == null) {
            return;
        }

        Player player = Bukkit.getPlayer(profile.playerId());
        boolean online = player != null && player.isOnline();

        if (!online || !profile.bossBarEnabled()) {
            closeForPlayer(profile.playerId(), HudAudienceCloseReason.MANUAL);
            return;
        }

        BossBarState state = createState(profile);
        UUID existingBarId = barIdsByPlayer.get(profile.playerId());
        if (existingBarId != null) {
            BossBarUpdateResult updateResult = service.update(existingBarId, state);
            if (updateResult == BossBarUpdateResult.APPLIED
                    || updateResult == BossBarUpdateResult.THROTTLED
                    || updateResult == BossBarUpdateResult.DEDUPED) {
                return;
            }
            closeForPlayer(profile.playerId(), HudAudienceCloseReason.ERROR);
        }

        BossBarSession opened = service.open(new BossBarOpenRequest(profile.playerId(), BAR_KEY, state));
        barIdsByPlayer.put(profile.playerId(), opened.barId());
    }

    private void closeForPlayer(UUID playerId, HudAudienceCloseReason reason) {
        BossBarService service = this.bossBarService;
        if (service == null) {
            return;
        }
        UUID barId = barIdsByPlayer.remove(playerId);
        if (barId == null) {
            service.closeAllByPlayer(playerId, reason);
            return;
        }
        service.close(barId, reason);
    }

    private BossBarState createState(LevelProfile profile) {
        double ratio = progressRatio(profile);
        String titleTemplate = messageService.raw(
                "bossbar-title",
                "&bLv {level} &7| &f{points}&7p &8(&a{progress_pct}%&8)"
        );
        String title = messageService.render("bossbar-title", Map.of(
                "level", String.valueOf(profile.level()),
                "points", String.valueOf(profile.points()),
                "next", String.valueOf(profile.pointsToNextLevel()),
                "progress_pct", String.format(java.util.Locale.US, "%.2f", ratio * 100.0D)
        ));
        if (title.equals("bossbar-title")) {
            // Fallback if key missing: render raw template manually.
            title = org.bukkit.ChatColor.translateAlternateColorCodes('&',
                    titleTemplate
                            .replace("{level}", String.valueOf(profile.level()))
                            .replace("{points}", String.valueOf(profile.points()))
                            .replace("{next}", String.valueOf(profile.pointsToNextLevel()))
                            .replace("{progress_pct}", String.format(java.util.Locale.US, "%.2f", ratio * 100.0D))
            );
        }

        HudBarColor color = parseColor(plugin.getConfig().getString("bossbar.color", "BLUE"));
        HudBarStyle style = parseStyle(plugin.getConfig().getString("bossbar.style", "SOLID"));
        return new BossBarState(title, (float) ratio, color, style, true);
    }

    private boolean isBossBarAvailable() {
        CapabilityRegistry registry = this.capabilityRegistry;
        return registry != null && registry.isAvailable(StandardCapabilities.BOSSBAR);
    }

    private double progressRatio(LevelProfile profile) {
        if (profile.pointsToNextLevel() <= 0L) {
            return 1.0D;
        }
        double ratio = profile.pointsIntoLevel() / (double) profile.pointsToNextLevel();
        return Math.max(0.0D, Math.min(1.0D, ratio));
    }

    private HudBarColor parseColor(String raw) {
        try {
            return HudBarColor.valueOf(String.valueOf(raw).trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return HudBarColor.BLUE;
        }
    }

    private HudBarStyle parseStyle(String raw) {
        try {
            return HudBarStyle.valueOf(String.valueOf(raw).trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return HudBarStyle.SOLID;
        }
    }
}
