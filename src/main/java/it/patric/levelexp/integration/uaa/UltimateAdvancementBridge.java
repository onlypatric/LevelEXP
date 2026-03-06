package it.patric.levelexp.integration.uaa;

import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.api.model.LevelProgressSnapshot;
import it.patric.levelexp.core.port.ProfileRepository;
import it.patric.levelexp.infrastructure.storage.StorageUnavailableException;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

public class UltimateAdvancementBridge {

    private final JavaPlugin plugin;
    private final LevelExpService levelExpService;
    private final ProfileRepository profileRepository;
    private volatile boolean initialized = false;
    private volatile AdvancementsConfigLoader.AdvancementsSettings settings = AdvancementsConfigLoader.AdvancementsSettings.disabled();
    private volatile AdvancementService advancementService = new NoOpAdvancementService();

    public UltimateAdvancementBridge(JavaPlugin plugin, LevelExpService levelExpService, ProfileRepository profileRepository) {
        this.plugin = plugin;
        this.levelExpService = levelExpService;
        this.profileRepository = profileRepository;
    }

    UltimateAdvancementBridge(
            JavaPlugin plugin,
            LevelExpService levelExpService,
            ProfileRepository profileRepository,
            AdvancementsConfigLoader.AdvancementsSettings settings,
            AdvancementService advancementService
    ) {
        this.plugin = plugin;
        this.levelExpService = levelExpService;
        this.profileRepository = profileRepository;
        this.settings = settings == null ? AdvancementsConfigLoader.AdvancementsSettings.disabled() : settings;
        this.advancementService = advancementService == null ? new NoOpAdvancementService() : advancementService;
        this.initialized = true;
    }

    public synchronized void initialize() {
        if (initialized) {
            return;
        }

        settings = new AdvancementsConfigLoader().load(plugin);
        if (!settings.enabled()) {
            plugin.getLogger().info("Advancements integration disabled by config.");
            advancementService = new NoOpAdvancementService();
            initialized = true;
            return;
        }

        Plugin uaaPlugin = Bukkit.getPluginManager().getPlugin("UltimateAdvancementAPI");
        if (uaaPlugin == null || !uaaPlugin.isEnabled()) {
            plugin.getLogger().info("UltimateAdvancementAPI not found: advancements bridge running in no-op mode.");
            advancementService = new NoOpAdvancementService();
            initialized = true;
            return;
        }

        advancementService = UaaAdvancementService.tryCreate(plugin);
        if (!advancementService.available()) {
            plugin.getLogger().warning("UltimateAdvancementAPI bridge unavailable, falling back to no-op.");
        } else {
            plugin.getLogger().info("UltimateAdvancementAPI bridge enabled.");
        }
        initialized = true;
    }

    public boolean isEnabled() {
        ensureInitialized();
        return settings.enabled();
    }

    public boolean isRetroSyncEnabled() {
        ensureInitialized();
        return settings.retroSyncEnabled();
    }

    public void onLevelUp(LevelProgressSnapshot snapshot) {
        if (snapshot == null || !snapshot.levelUp()) {
            return;
        }
        ensureInitialized();
        if (!settings.enabled()) {
            return;
        }

        UUID playerId = snapshot.playerId();
        Player player = Bukkit.getPlayer(playerId);
        if (player == null || !player.isOnline()) {
            return;
        }

        int syncedLevel = safeLoadSyncLevel(playerId);
        int start = Math.max(syncedLevel + 1, snapshot.oldLevel() + 1);
        int end = Math.min(snapshot.newLevel(), settings.maxGeneratedLevel());
        if (end < start) {
            return;
        }

        grantLevelRange(player, start, end);
        safeSaveSyncLevel(playerId, end);
    }

    public void retroSync(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        ensureInitialized();
        if (!settings.enabled() || !settings.retroSyncEnabled()) {
            return;
        }

        UUID playerId = player.getUniqueId();
        LevelProfile profile = levelExpService.getProfile(playerId);
        int target = Math.min(settings.maxGeneratedLevel(), Math.max(1, profile.level()));
        int synced = safeLoadSyncLevel(playerId);
        if (target <= synced) {
            return;
        }
        grantLevelRange(player, synced + 1, target);
        safeSaveSyncLevel(playerId, target);
    }

    public void retroSyncOnlinePlayers(Collection<? extends Player> players) {
        if (players == null || players.isEmpty()) {
            return;
        }
        for (Player player : players) {
            retroSync(player);
        }
    }

    private void grantLevelRange(Player player, int startInclusive, int endInclusive) {
        Set<Integer> milestones = settings.milestones();
        for (int level = startInclusive; level <= endInclusive; level++) {
            String levelKey = "levelexp:level_" + level;
            String levelTitle = template(settings.standard().title(), level, levelKey);
            advancementService.grantLevel(
                    player,
                    level,
                    levelKey,
                    levelTitle,
                    settings.standard().frame(),
                    settings.standard().icon()
            );
            if (milestones.contains(level)) {
                String milestoneKey = "levelexp:milestone_" + level;
                String milestoneTitle = template(settings.epic().title(), level, milestoneKey);
                advancementService.grantLevel(
                        player,
                        level,
                        milestoneKey,
                        milestoneTitle,
                        settings.epic().frame(),
                        settings.epic().icon()
                );
            }
        }
    }

    private String template(String raw, int level, String key) {
        if (raw == null || raw.isBlank()) {
            return key;
        }
        return raw
                .replace("{level}", String.valueOf(level))
                .replace("{key}", key)
                .replace("{provider}", settings.provider().toLowerCase(Locale.ROOT));
    }

    private void ensureInitialized() {
        if (!initialized) {
            initialize();
        }
    }

    private int safeLoadSyncLevel(UUID playerId) {
        try {
            return Math.max(0, profileRepository.loadAdvancementSyncLevel(playerId));
        } catch (StorageUnavailableException ex) {
            plugin.getLogger().warning("Unable to load advancement sync state backend=" + ex.backendId());
            return 0;
        }
    }

    private void safeSaveSyncLevel(UUID playerId, int level) {
        try {
            profileRepository.saveAdvancementSyncLevel(playerId, Math.max(0, level));
        } catch (StorageUnavailableException ex) {
            plugin.getLogger().warning("Unable to save advancement sync state backend=" + ex.backendId());
        }
    }
}
