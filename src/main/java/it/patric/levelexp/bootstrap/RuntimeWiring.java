package it.patric.levelexp.bootstrap;

import dev.patric.commonlib.api.CommonComponent;
import dev.patric.commonlib.api.CommonContext;
import dev.patric.commonlib.api.CommonRuntime;
import dev.patric.commonlib.api.bootstrap.RuntimeBootstrap;
import dev.patric.commonlib.api.error.OperationResult;
import dev.patric.commonlib.adapter.bossbar.paper.PaperBossBarAdapterComponent;
import dev.patric.commonlib.adapter.invui.InvUiAdapterComponent;
import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.progression.ProgressionSourceService;
import it.patric.levelexp.core.config.LevelsConfigLoader;
import it.patric.levelexp.core.config.RewardsConfigLoader;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import it.patric.levelexp.core.domain.LevelStateResolver;
import it.patric.levelexp.core.domain.RewardPolicyService;
import it.patric.levelexp.core.port.ProfileRepository;
import it.patric.levelexp.core.service.BossBarFacade;
import it.patric.levelexp.core.service.GuiFacade;
import it.patric.levelexp.core.service.LevelExpServiceImpl;
import it.patric.levelexp.core.service.MessageService;
import it.patric.levelexp.core.service.RewardDispatchService;
import it.patric.levelexp.infrastructure.reward.ConsoleCommandRewardExecutor;
import it.patric.levelexp.infrastructure.storage.StorageRouter;
import it.patric.levelexp.integration.dialog.LevelProfileDialogController;
import it.patric.levelexp.integration.gui.LevelProfileGuiController;
import it.patric.levelexp.integration.cluster.ClusterSyncManager;
import it.patric.levelexp.integration.progression.MobClassifier;
import it.patric.levelexp.integration.progression.PlayerActivityTracker;
import it.patric.levelexp.integration.progression.ProgressionConfigLoader;
import it.patric.levelexp.integration.progression.ProgressionConfigModel;
import it.patric.levelexp.integration.progression.ProgressionHookListener;
import it.patric.levelexp.integration.progression.ProgressionPolicyEngine;
import it.patric.levelexp.integration.progression.ProgressionRateLimiterRegistry;
import it.patric.levelexp.integration.progression.ProgressionReasonBuilder;
import it.patric.levelexp.integration.progression.ProgressionSourceServiceImpl;
import it.patric.levelexp.integration.uaa.LevelAdvancementListener;
import it.patric.levelexp.integration.uaa.UltimateAdvancementBridge;
import java.util.Map;
import org.bukkit.configuration.file.FileConfiguration;

public class RuntimeWiring {

    private final LevelExpPlugin plugin;

    public RuntimeWiring(LevelExpPlugin plugin) {
        this.plugin = plugin;
    }

    public BootstrapBundle bootstrap() {
        FileConfiguration config = plugin.getConfig();

        String curveMode = config.getString("curve.mode", "legacy");
        boolean piecewiseMode = curveMode != null && curveMode.equalsIgnoreCase("piecewise");

        long basePoints = Math.max(
                1L,
                piecewiseMode
                        ? config.getLong("curve.pre50.base_points", config.getLong("curve.base_points", 100L))
                        : config.getLong("curve.base_points", 100L)
        );
        double growthFactor = Math.max(
                1.01D,
                piecewiseMode
                        ? config.getDouble("curve.pre50.growth_factor", config.getDouble("curve.growth_factor", 1.20D))
                        : config.getDouble("curve.growth_factor", 1.20D)
        );
        int postStartLevel = Math.max(2, config.getInt("curve.post50.start_level", 50));
        double postGrowthFactor = Math.max(1.01D, config.getDouble("curve.post50.growth_factor", 1.11D));
        int maxLevel = config.getInt("curve.max_level", 0);

        LevelCurveCalculator formulaCalculator = new LevelCurveCalculator(
                basePoints,
                growthFactor,
                Map.of(),
                piecewiseMode
                        ? new LevelCurveCalculator.PiecewiseSettings(true, postStartLevel, postGrowthFactor)
                        : LevelCurveCalculator.PiecewiseSettings.disabled()
        );
        LevelsConfigLoader levelsConfigLoader = new LevelsConfigLoader(plugin);
        Map<Integer, Long> levelOverrides = levelsConfigLoader.loadValidatedOverrides(formulaCalculator);

        LevelCurveCalculator levelCurveCalculator = new LevelCurveCalculator(
                basePoints,
                growthFactor,
                levelOverrides,
                formulaCalculator.piecewiseSettings()
        );
        LevelStateResolver levelStateResolver = new LevelStateResolver(levelCurveCalculator, maxLevel);
        RewardPolicyService rewardPolicyService = new RewardPolicyService();
        MessageService messageService = new MessageService(plugin);
        BossBarFacade bossBarFacade = new BossBarFacade(plugin, messageService);

        StorageRouter storageRouter = new StorageRouter(plugin, config);
        ProfileRepository profileRepository = storageRouter;

        ConsoleCommandRewardExecutor commandRewardExecutor = new ConsoleCommandRewardExecutor(plugin);
        RewardDispatchService rewardDispatchService = new RewardDispatchService(plugin, commandRewardExecutor);
        RewardsConfigLoader.RewardsConfig rewardsConfig = new RewardsConfigLoader(plugin).load();
        rewardDispatchService.configure(rewardsConfig.rewardsByLevel(), rewardsConfig.replayPolicy());

        LevelExpServiceImpl levelExpService = new LevelExpServiceImpl(
                plugin,
                profileRepository,
                levelCurveCalculator,
                levelStateResolver,
                rewardPolicyService,
                rewardDispatchService,
                bossBarFacade
        );

        LevelProfileGuiController levelProfileGuiController = new LevelProfileGuiController(plugin, levelExpService);
        LevelProfileDialogController levelProfileDialogController = new LevelProfileDialogController(
                plugin,
                levelExpService,
                messageService,
                levelProfileGuiController
        );
        GuiFacade guiFacade = new GuiFacade(messageService, levelProfileGuiController);

        ProgressionConfigModel progressionConfig = new ProgressionConfigLoader(plugin).load();
        ProgressionSourceServiceImpl progressionSourceService = new ProgressionSourceServiceImpl(
                plugin,
                levelExpService,
                profileRepository,
                levelCurveCalculator,
                progressionConfig,
                new ProgressionReasonBuilder(),
                new ProgressionPolicyEngine(
                        progressionConfig,
                        new ProgressionRateLimiterRegistry(),
                        new ProgressionReasonBuilder()
                ),
                new PlayerActivityTracker()
        );
        ProgressionHookListener progressionHookListener = new ProgressionHookListener(
                plugin,
                progressionSourceService,
                new MobClassifier(progressionConfig.mobClassification())
        );
        ClusterSyncManager clusterSyncManager = new ClusterSyncManager(
                plugin,
                storageRouter,
                profileRepository,
                levelExpService,
                bossBarFacade,
                guiFacade,
                messageService
        );
        UltimateAdvancementBridge ultimateAdvancementBridge = new UltimateAdvancementBridge(
                plugin,
                levelExpService,
                profileRepository
        );
        LevelAdvancementListener levelAdvancementListener = new LevelAdvancementListener(plugin, ultimateAdvancementBridge);

        ServiceRegistry appServices = new ServiceRegistry(
                storageRouter,
                levelCurveCalculator,
                levelStateResolver,
                rewardPolicyService,
                profileRepository,
                rewardDispatchService,
                messageService,
                bossBarFacade,
                guiFacade,
                levelProfileGuiController,
                levelProfileDialogController,
                levelExpService,
                progressionSourceService,
                progressionHookListener,
                clusterSyncManager,
                ultimateAdvancementBridge,
                levelAdvancementListener
        );

        OperationResult<CommonRuntime> built = RuntimeBootstrap.build(plugin, builder ->
                builder.component(new InvUiAdapterComponent())
                        .component(new PaperBossBarAdapterComponent())
                        .component(new LevelExpRuntimeComponent(levelExpService, appServices))
        );
        if (built.isFailure()) {
            throw new IllegalStateException(
                    "Unable to build CommonRuntime for LevelEXP",
                    built.errorOrNull() == null ? null : built.errorOrNull().cause()
            );
        }

        return new BootstrapBundle(built.valueOrNull(), appServices);
    }

    public void registerCommonRuntime(CommonRuntime runtime) {
        OperationResult<Void> loaded = RuntimeBootstrap.safeLoad(runtime);
        if (loaded.isFailure()) {
            throw new IllegalStateException("Runtime onLoad failed", loaded.errorOrNull() == null ? null : loaded.errorOrNull().cause());
        }
    }

    private static final class LevelExpRuntimeComponent implements CommonComponent {

        private final LevelExpService levelExpService;
        private final ServiceRegistry appRegistry;

        private LevelExpRuntimeComponent(LevelExpService levelExpService, ServiceRegistry appRegistry) {
            this.levelExpService = levelExpService;
            this.appRegistry = appRegistry;
        }

        @Override
        public String id() {
            return "levelexp-runtime-component";
        }

        @Override
        public void onLoad(CommonContext context) {
            context.services().register(LevelExpService.class, levelExpService);
            context.services().register(ProgressionSourceService.class, appRegistry.progressionSourceService());
            context.services().register(ServiceRegistry.class, appRegistry);
        }
    }

    public record BootstrapBundle(CommonRuntime runtime, ServiceRegistry serviceRegistry) {
    }
}
