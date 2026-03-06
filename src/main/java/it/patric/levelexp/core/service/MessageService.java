package it.patric.levelexp.core.service;

import java.io.File;
import java.util.Map;
import java.util.Objects;
import org.bukkit.ChatColor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public class MessageService {

    private final JavaPlugin plugin;
    private FileConfiguration messages;

    public MessageService(JavaPlugin plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        reload();
    }

    public void reload() {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        this.messages = YamlConfiguration.loadConfiguration(file);
    }

    public String get(String key) {
        return render(key, Map.of());
    }

    public String raw(String key, String defaultValue) {
        return messages.getString(key, defaultValue);
    }

    public String render(String key, Map<String, String> replacements) {
        String raw = messages.getString(key, key);
        String withPrefix = raw.replace("{prefix}", messages.getString("prefix", ""));
        String rendered = withPrefix;
        for (Map.Entry<String, String> entry : replacements.entrySet()) {
            rendered = rendered.replace("{" + entry.getKey() + "}", String.valueOf(entry.getValue()));
        }
        return ChatColor.translateAlternateColorCodes('&', rendered);
    }
}
