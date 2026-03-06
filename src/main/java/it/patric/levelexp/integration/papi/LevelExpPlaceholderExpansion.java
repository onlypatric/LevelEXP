package it.patric.levelexp.integration.papi;

import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.core.service.MessageService;
import java.util.Locale;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class LevelExpPlaceholderExpansion extends PlaceholderExpansion {

    private final LevelExpPlugin plugin;
    private final LevelExpService service;
    private final MessageService messageService;

    public LevelExpPlaceholderExpansion(LevelExpPlugin plugin, LevelExpService service, MessageService messageService) {
        this.plugin = plugin;
        this.service = service;
        this.messageService = messageService;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "levelexp";
    }

    @Override
    public @NotNull String getAuthor() {
        return String.join(",", plugin.getDescription().getAuthors());
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
        if (player == null || player.getUniqueId() == null) {
            return "0";
        }

        LevelProfile profile = service.getProfile(player.getUniqueId());
        String key = params.toLowerCase(Locale.ROOT);
        double ratio = ratio(profile);
        return switch (key) {
            case "level" -> String.valueOf(profile.level());
            case "points" -> String.valueOf(profile.points());
            case "progress_pct" -> String.format(Locale.US, "%.2f", ratio * 100.0D);
            case "next_level_points" -> String.valueOf(profile.pointsToNextLevel());
            case "bossbar_enabled" -> String.valueOf(profile.bossBarEnabled());
            case "points_into_level" -> String.valueOf(profile.pointsIntoLevel());
            case "points_to_next_level" -> String.valueOf(profile.pointsToNextLevel());
            case "progress_ratio" -> String.format(Locale.US, "%.2f", ratio);
            case "progress_bar" -> progressBar(ratio);
            default -> null;
        };
    }

    private double ratio(LevelProfile profile) {
        if (profile.pointsToNextLevel() <= 0L) {
            return 1.0D;
        }
        double ratio = profile.pointsIntoLevel() / (double) profile.pointsToNextLevel();
        return Math.max(0.0D, Math.min(1.0D, ratio));
    }

    private String progressBar(double ratio) {
        int segments = Math.max(1, plugin.getConfig().getInt("gui.progress_bar.segments", 10));
        int filledCount = (int) Math.round(ratio * segments);
        filledCount = Math.max(0, Math.min(segments, filledCount));

        String filled = messageService.raw("bossbar-format-progress-bar-filled", "|");
        String empty = messageService.raw("bossbar-format-progress-bar-empty", ".");

        return filled.repeat(filledCount) + empty.repeat(segments - filledCount);
    }
}
