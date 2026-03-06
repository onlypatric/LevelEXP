package it.patric.levelexp.bootstrap;

import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import it.patric.levelexp.core.domain.LevelStateResolver;
import it.patric.levelexp.core.domain.RewardPolicyService;
import it.patric.levelexp.core.port.ProfileRepository;
import it.patric.levelexp.core.service.BossBarFacade;
import it.patric.levelexp.core.service.GuiFacade;
import it.patric.levelexp.core.service.MessageService;
import it.patric.levelexp.core.service.RewardDispatchService;
import it.patric.levelexp.infrastructure.storage.StorageRouter;
import it.patric.levelexp.integration.dialog.LevelProfileDialogController;
import it.patric.levelexp.integration.gui.LevelProfileGuiController;
import it.patric.levelexp.integration.progression.ProgressionHookListener;
import it.patric.levelexp.api.progression.ProgressionSourceService;
import it.patric.levelexp.integration.cluster.ClusterSyncManager;
import it.patric.levelexp.integration.uaa.LevelAdvancementListener;
import it.patric.levelexp.integration.uaa.UltimateAdvancementBridge;

public record ServiceRegistry(
        StorageRouter storageRouter,
        LevelCurveCalculator levelCurveCalculator,
        LevelStateResolver levelStateResolver,
        RewardPolicyService rewardPolicyService,
        ProfileRepository profileRepository,
        RewardDispatchService rewardDispatchService,
        MessageService messageService,
        BossBarFacade bossBarFacade,
        GuiFacade guiFacade,
        LevelProfileGuiController levelProfileGuiController,
        LevelProfileDialogController levelProfileDialogController,
        LevelExpService levelExpService,
        ProgressionSourceService progressionSourceService,
        ProgressionHookListener progressionHookListener,
        ClusterSyncManager clusterSyncManager,
        UltimateAdvancementBridge ultimateAdvancementBridge,
        LevelAdvancementListener levelAdvancementListener
) {
    public String selectedStorage() {
        return storageRouter.selectedStorage();
    }
}
