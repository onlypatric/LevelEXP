package it.patric.levelexp.core.service;

import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.api.event.LevelChangedEvent;
import it.patric.levelexp.api.event.LevelDownEvent;
import it.patric.levelexp.api.model.LevelProfile;
import it.patric.levelexp.api.model.LevelProgressSnapshot;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import it.patric.levelexp.core.domain.LevelStateResolver;
import it.patric.levelexp.core.domain.RewardPolicyService;
import it.patric.levelexp.core.model.RewardDefinition;
import it.patric.levelexp.core.port.ProfileRepository;
import it.patric.levelexp.infrastructure.reward.ConsoleCommandRewardExecutor;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevelExpServiceImplFallbackPathTest {

    private ServerMock server;
    private LevelExpPlugin plugin;
    private InMemoryProfileRepository repository;
    private LevelCurveCalculator curveCalculator;
    private RewardPolicyService rewardPolicyService;
    private RewardDispatchService rewardDispatchService;
    private BossBarFacade bossBarFacade;
    private LevelExpServiceImpl service;

    @BeforeEach
    void setup() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(LevelExpPlugin.class);
        repository = new InMemoryProfileRepository();
        curveCalculator = new LevelCurveCalculator(100L, 1.20D);
        rewardPolicyService = new RewardPolicyService();
        rewardDispatchService = new RewardDispatchService(
                plugin,
                new ConsoleCommandRewardExecutor(plugin)
        );
        rewardDispatchService.configure(Map.of(), RewardPolicyService.ReplayPolicy.ONE_TIME);
        bossBarFacade = new BossBarFacade(plugin, new MessageService(plugin));

        service = createService(curveCalculator, new LevelStateResolver(curveCalculator, 0));
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void shouldApplyFallbackMutationsAndNormalizeReasons() {
        UUID playerId = UUID.randomUUID();
        long levelThree = curveCalculator.pointsRequiredForLevel(3);

        LevelProgressSnapshot add = service.addPoints(playerId, levelThree, null);
        assertEquals("unspecified", add.reason());
        assertEquals(3, add.newLevel());

        LevelProgressSnapshot removeNoop = service.removePoints(playerId, 0L, null);
        assertEquals("noop:invalid-amount", removeNoop.reason());
        assertEquals(levelThree, removeNoop.newPoints());

        LevelProgressSnapshot setNegative = service.setPoints(playerId, -25L, "neg");
        assertEquals(0L, setNegative.newPoints());
        assertEquals(1, setNegative.newLevel());
    }

    @Test
    void shouldClampOnOverflowAndClampSetLevelInput() {
        UUID playerId = UUID.randomUUID();
        LevelCurveCalculator overflowCurve = new LevelCurveCalculator(100L, 1.20D);
        LevelStateResolver cheapResolver = new LevelStateResolver(overflowCurve, 10) {
            @Override
            public ResolvedState resolve(long points) {
                return new ResolvedState(1, Math.min(points, 100L), 100L, 0.5D, 0L, 100L);
            }
        };
        LevelExpServiceImpl overflowService = createService(overflowCurve, cheapResolver);

        repository.save(new LevelProfile(playerId, Long.MAX_VALUE - 3L, 1, 0L, 100L, true, Set.of()));
        LevelProgressSnapshot overflow = overflowService.addPoints(playerId, 100L, "overflow");
        assertEquals(Long.MAX_VALUE, overflow.newPoints());

        LevelProgressSnapshot setLevel = overflowService.setLevel(playerId, -5, null, false);
        assertEquals(1, setLevel.newLevel());
        assertEquals(0L, setLevel.newPoints());
        assertEquals("set-level", setLevel.reason());
    }

    @Test
    void shouldEmitDownEventAndKeepReasonOnRecompute() {
        UUID playerId = UUID.randomUUID();
        List<String> events = new ArrayList<>();
        server.getPluginManager().registerEvents(new LevelDownProbe(events), plugin);

        service.setPoints(playerId, curveCalculator.pointsRequiredForLevel(4), "up");
        service.setPoints(playerId, 0L, "down");
        LevelProgressSnapshot recompute = service.recompute(playerId, null);

        assertEquals("recompute", recompute.reason());
        assertTrue(events.contains("changed"));
        assertTrue(events.contains("down"));
    }

    @Test
    void shouldApplyBossbarFlagThroughRepositoryInFallbackPath() {
        UUID playerId = UUID.randomUUID();
        service.setPoints(playerId, 200L, "seed");

        boolean updated = service.setBossBarEnabled(playerId, false);
        assertTrue(updated);
        assertFalse(service.getProfile(playerId).bossBarEnabled());
    }

    @Test
    void shouldSerializeConcurrentFallbackWrites() throws Exception {
        UUID playerId = UUID.randomUUID();
        int operations = 150;
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(6)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < operations; i++) {
                futures.add(executor.submit(() -> {
                    try {
                        start.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(ex);
                    }
                    service.addPoints(playerId, 1L, "concurrent");
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(5, TimeUnit.SECONDS);
            }
        }

        LevelProgressSnapshot snapshot = service.recompute(playerId, "verify");
        assertEquals(operations, snapshot.newPoints());
    }

    @Test
    void shouldDeferFallbackSideEffectsWhenCalledAsync() throws Exception {
        UUID playerId = UUID.randomUUID();
        List<String> events = new ArrayList<>();
        server.getPluginManager().registerEvents(new LevelDownProbe(events), plugin);
        long levelTwo = curveCalculator.pointsRequiredForLevel(2);

        try (var executor = Executors.newSingleThreadExecutor()) {
            Future<LevelProgressSnapshot> future = executor.submit(() -> service.setPoints(playerId, levelTwo, "async"));
            LevelProgressSnapshot snapshot = future.get(5, TimeUnit.SECONDS);
            assertEquals(2, snapshot.newLevel());
            assertTrue(events.isEmpty());
            server.getScheduler().performOneTick();
            assertTrue(events.contains("changed"));
        }
    }

    private static final class InMemoryProfileRepository implements ProfileRepository {

        private final Map<UUID, LevelProfile> store = new ConcurrentHashMap<>();

        @Override
        public Optional<LevelProfile> load(UUID playerId) {
            return Optional.ofNullable(store.get(playerId));
        }

        @Override
        public void save(LevelProfile profile) {
            store.put(profile.playerId(), copy(profile));
        }

        @Override
        public boolean setBossBarEnabled(UUID playerId, boolean enabled) {
            LevelProfile current = store.get(playerId);
            LevelProfile base = current == null ? LevelProfile.empty(playerId) : current;
            store.put(playerId, new LevelProfile(
                    base.playerId(),
                    base.points(),
                    base.level(),
                    base.pointsIntoLevel(),
                    base.pointsToNextLevel(),
                    enabled,
                    new HashSet<>(base.awardedLevels())
            ));
            return true;
        }

        private LevelProfile copy(LevelProfile source) {
            return new LevelProfile(
                    source.playerId(),
                    source.points(),
                    source.level(),
                    source.pointsIntoLevel(),
                    source.pointsToNextLevel(),
                    source.bossBarEnabled(),
                    Set.copyOf(source.awardedLevels())
            );
        }
    }

    private LevelExpServiceImpl createService(LevelCurveCalculator calculator, LevelStateResolver resolver) {
        return new LevelExpServiceImpl(
                plugin,
                repository,
                calculator,
                resolver,
                rewardPolicyService,
                rewardDispatchService,
                bossBarFacade
        );
    }

    private static final class LevelDownProbe implements Listener {

        private final List<String> events;
        private final AtomicInteger counter = new AtomicInteger();

        private LevelDownProbe(List<String> events) {
            this.events = events;
        }

        @EventHandler
        public void onChanged(LevelChangedEvent ignored) {
            events.add("changed");
            counter.incrementAndGet();
        }

        @EventHandler
        public void onDown(LevelDownEvent ignored) {
            events.add("down");
            counter.incrementAndGet();
        }
    }
}
