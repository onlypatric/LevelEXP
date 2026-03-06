package it.patric.levelexp;

import dev.patric.commonlib.api.CommonRuntime;
import dev.patric.commonlib.api.bootstrap.RuntimeBootstrap;
import dev.patric.commonlib.api.capability.CapabilityRegistry;
import dev.patric.commonlib.api.dialog.DialogService;
import dev.patric.commonlib.api.dialog.DialogTemplateRegistry;
import dev.patric.commonlib.api.error.OperationResult;
import dev.patric.commonlib.api.gui.GuiSessionService;
import dev.patric.commonlib.api.hud.BossBarService;
import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.bootstrap.RuntimeWiring;
import it.patric.levelexp.bootstrap.ServiceRegistry;
import it.patric.levelexp.command.LevelExpCommandComponent;
import it.patric.levelexp.api.progression.ProgressionSourceService;
import it.patric.levelexp.integration.papi.LevelExpPlaceholderExpansion;
import org.bukkit.Bukkit;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public class LevelExpPlugin extends JavaPlugin {

    private CommonRuntime runtime;
    private ServiceRegistry serviceRegistry;
    private RuntimeWiring runtimeWiring;
    private LevelExpPlaceholderExpansion placeholderExpansion;

    @Override
    public void onLoad() {
        saveDefaultConfig();
        saveResourceIfMissing("messages.yml");
        saveResourceIfMissing("levels.yml");
        saveResourceIfMissing("rewards.yml");
        saveResourceIfMissing("progression.yml");
        saveResourceIfMissing("advancements.yml");

        runtimeWiring = new RuntimeWiring(this);
        RuntimeWiring.BootstrapBundle bundle = runtimeWiring.bootstrap();
        this.runtime = bundle.runtime();
        this.serviceRegistry = bundle.serviceRegistry();

        runtimeWiring.registerCommonRuntime(runtime);
    }

    @Override
    public void onEnable() {
        OperationResult<Void> enableResult = RuntimeBootstrap.safeEnable(runtime);
        if (enableResult.isFailure()) {
            throw new IllegalStateException(
                    "Unable to enable LevelEXP common runtime",
                    enableResult.errorOrNull() == null ? null : enableResult.errorOrNull().cause()
            );
        }
        serviceRegistry.storageRouter().startHealthChecks();
        serviceRegistry.messageService().reload();
        serviceRegistry.clusterSyncManager().start();

        CapabilityRegistry capabilityRegistry = runtime.services().require(CapabilityRegistry.class);
        GuiSessionService guiSessionService = runtime.services().require(GuiSessionService.class);
        DialogService dialogService = runtime.services().require(DialogService.class);
        DialogTemplateRegistry dialogTemplateRegistry = runtime.services().require(DialogTemplateRegistry.class);
        BossBarService bossBarService = runtime.services().require(BossBarService.class);

        serviceRegistry.guiFacade().bind(guiSessionService, capabilityRegistry);
        serviceRegistry.levelProfileDialogController().bind(dialogService, dialogTemplateRegistry, capabilityRegistry);
        serviceRegistry.levelProfileDialogController().registerTemplates();
        serviceRegistry.bossBarFacade().bind(bossBarService, capabilityRegistry);
        serviceRegistry.bossBarFacade().startReconcile(
                getConfig().getInt("bossbar.refresh_ticks", 100),
                Bukkit::getOnlinePlayers,
                playerId -> serviceRegistry.levelExpService().getProfile(playerId)
        );

        Bukkit.getServicesManager().register(
                LevelExpService.class,
                serviceRegistry.levelExpService(),
                this,
                ServicePriority.Normal
        );
        Bukkit.getServicesManager().register(
                ProgressionSourceService.class,
                serviceRegistry.progressionSourceService(),
                this,
                ServicePriority.Normal
        );

        LevelExpCommandComponent commandComponent = new LevelExpCommandComponent(
                this,
                serviceRegistry.levelExpService(),
                serviceRegistry.storageRouter(),
                serviceRegistry.guiFacade(),
                serviceRegistry.levelProfileDialogController(),
                serviceRegistry.messageService(),
                serviceRegistry.clusterSyncManager()
        );
        if (getCommand("levelexp") != null) {
            getCommand("levelexp").setExecutor(commandComponent);
            getCommand("levelexp").setTabCompleter(commandComponent);
        }

        getServer().getPluginManager().registerEvents(serviceRegistry.progressionHookListener(), this);
        serviceRegistry.progressionHookListener().start();

        serviceRegistry.ultimateAdvancementBridge().initialize();
        getServer().getPluginManager().registerEvents(serviceRegistry.levelAdvancementListener(), this);
        serviceRegistry.ultimateAdvancementBridge().retroSyncOnlinePlayers(Bukkit.getOnlinePlayers());

        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            placeholderExpansion = new LevelExpPlaceholderExpansion(
                    this,
                    serviceRegistry.levelExpService(),
                    serviceRegistry.messageService()
            );
            placeholderExpansion.register();
        }

        getLogger().info("LevelEXP enabled. storage=" + serviceRegistry.selectedStorage());
    }

    @Override
    public void onDisable() {
        Bukkit.getServicesManager().unregisterAll(this);
        if (placeholderExpansion != null) {
            placeholderExpansion.unregister();
        }
        if (serviceRegistry != null) {
            serviceRegistry.bossBarFacade().stop();
            serviceRegistry.clusterSyncManager().stop();
        }
        if (runtime != null) {
            RuntimeBootstrap.safeDisable(runtime);
        }
        if (serviceRegistry != null && serviceRegistry.progressionHookListener() != null) {
            serviceRegistry.progressionHookListener().stop();
        }
        if (serviceRegistry != null && serviceRegistry.profileRepository() != null) {
            serviceRegistry.profileRepository().close();
        }
    }

    public ServiceRegistry serviceRegistry() {
        return serviceRegistry;
    }

    private void saveResourceIfMissing(String resourcePath) {
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            getLogger().warning("Unable to create plugin data folder: " + getDataFolder().getAbsolutePath());
            return;
        }
        java.io.File target = new java.io.File(getDataFolder(), resourcePath);
        if (!target.exists()) {
            saveResource(resourcePath, false);
        }
    }
}
