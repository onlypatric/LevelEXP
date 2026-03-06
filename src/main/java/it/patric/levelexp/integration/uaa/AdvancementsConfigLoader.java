package it.patric.levelexp.integration.uaa;

import java.io.File;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public final class AdvancementsConfigLoader {

    private static final String ROOT = "advancements";

    public AdvancementsSettings load(JavaPlugin plugin) {
        File file = new File(plugin.getDataFolder(), "advancements.yml");
        if (!file.exists()) {
            return AdvancementsSettings.disabled();
        }

        FileConfiguration config = YamlConfiguration.loadConfiguration(file);
        boolean enabled = config.getBoolean(ROOT + ".enabled", true);
        String provider = normalize(config.getString(ROOT + ".provider", "uaa"));
        int maxGeneratedLevel = Math.max(1, config.getInt(ROOT + ".max_generated_level", 1000));
        boolean retroSyncEnabled = config.getBoolean(ROOT + ".retro_sync_enabled", true);

        Set<Integer> milestones = new LinkedHashSet<>();
        for (int value : config.getIntegerList(ROOT + ".milestones")) {
            if (value > 0) {
                milestones.add(value);
            }
        }
        if (milestones.isEmpty()) {
            milestones.add(10);
            milestones.add(25);
            milestones.add(50);
            milestones.add(75);
            milestones.add(100);
        }

        AdvancementTemplate standard = new AdvancementTemplate(
                config.getString(ROOT + ".standard.title", "Livello {level} raggiunto"),
                config.getString(ROOT + ".standard.description", ""),
                normalize(config.getString(ROOT + ".standard.frame", "task")),
                normalize(config.getString(ROOT + ".standard.icon", "experience_bottle"))
        );
        AdvancementTemplate epic = new AdvancementTemplate(
                config.getString(ROOT + ".epic.title", "Milestone epica: livello {level}"),
                config.getString(ROOT + ".epic.description", ""),
                normalize(config.getString(ROOT + ".epic.frame", "challenge")),
                normalize(config.getString(ROOT + ".epic.icon", "nether_star"))
        );

        return new AdvancementsSettings(enabled, provider, maxGeneratedLevel, retroSyncEnabled, Set.copyOf(milestones), standard, epic);
    }

    private String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    public record AdvancementsSettings(
            boolean enabled,
            String provider,
            int maxGeneratedLevel,
            boolean retroSyncEnabled,
            Set<Integer> milestones,
            AdvancementTemplate standard,
            AdvancementTemplate epic
    ) {
        public static AdvancementsSettings disabled() {
            return new AdvancementsSettings(
                    false,
                    "none",
                    1000,
                    false,
                    Set.of(10, 25, 50, 75, 100),
                    new AdvancementTemplate("", "", "task", "experience_bottle"),
                    new AdvancementTemplate("", "", "challenge", "nether_star")
            );
        }
    }

    public record AdvancementTemplate(
            String title,
            String description,
            String frame,
            String icon
    ) {
    }
}
