package it.patric.levelexp.integration.uaa;

import java.lang.reflect.Method;
import java.util.Locale;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

final class UaaAdvancementService implements AdvancementService {

    private final JavaPlugin plugin;
    private final Object uaaInstance;
    private final Method displayCustomToastMethod;
    private final Class<? extends Enum> frameEnumClass;
    private volatile long lastWarningAt = 0L;

    private UaaAdvancementService(
            JavaPlugin plugin,
            Object uaaInstance,
            Method displayCustomToastMethod,
            Class<? extends Enum> frameEnumClass
    ) {
        this.plugin = plugin;
        this.uaaInstance = uaaInstance;
        this.displayCustomToastMethod = displayCustomToastMethod;
        this.frameEnumClass = frameEnumClass;
    }

    @SuppressWarnings("unchecked")
    static AdvancementService tryCreate(JavaPlugin plugin) {
        try {
            Class<?> uaaClass = Class.forName("com.fren_gor.ultimateAdvancementAPI.UltimateAdvancementAPI");
            Class<?> frameClassRaw = Class.forName("com.fren_gor.ultimateAdvancementAPI.advancement.display.AdvancementFrameType");
            if (!Enum.class.isAssignableFrom(frameClassRaw)) {
                return new NoOpAdvancementService();
            }
            Class<? extends Enum> frameClass = (Class<? extends Enum>) frameClassRaw;

            Method getInstance = uaaClass.getMethod("getInstance", Plugin.class);
            Object instance = getInstance.invoke(null, plugin);
            Method displayCustomToast = uaaClass.getMethod(
                    "displayCustomToast",
                    Player.class,
                    ItemStack.class,
                    String.class,
                    frameClassRaw
            );
            return new UaaAdvancementService(plugin, instance, displayCustomToast, frameClass);
        } catch (Exception ex) {
            plugin.getLogger().warning("UltimateAdvancementAPI detected but bridge init failed: " + ex.getMessage());
            return new NoOpAdvancementService();
        }
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public void grantLevel(Player player, int level, String key, String title, String frame, String iconMaterial) {
        if (player == null || !player.isOnline()) {
            return;
        }
        try {
            ItemStack icon = new ItemStack(resolveMaterial(iconMaterial));
            @SuppressWarnings({"rawtypes", "unchecked"})
            Enum<?> frameType = Enum.valueOf((Class) frameEnumClass, normalizeFrame(frame));
            String finalTitle = title == null || title.isBlank() ? key : title;
            displayCustomToastMethod.invoke(uaaInstance, player, icon, finalTitle, frameType);
        } catch (Exception ex) {
            long now = System.currentTimeMillis();
            if (now - lastWarningAt > 10_000L) {
                lastWarningAt = now;
                plugin.getLogger().warning("Unable to grant UAA advancement key=" + key + ": " + ex.getMessage());
            }
        }
    }

    private String normalizeFrame(String frame) {
        if (frame == null || frame.isBlank()) {
            return "TASK";
        }
        String normalized = frame.trim().toUpperCase(Locale.ROOT);
        if (!normalized.equals("TASK") && !normalized.equals("GOAL") && !normalized.equals("CHALLENGE")) {
            return "TASK";
        }
        return normalized;
    }

    private Material resolveMaterial(String raw) {
        if (raw == null || raw.isBlank()) {
            return Material.EXPERIENCE_BOTTLE;
        }
        Material material = Material.matchMaterial(raw.trim().toUpperCase(Locale.ROOT));
        return material == null ? Material.EXPERIENCE_BOTTLE : material;
    }
}
