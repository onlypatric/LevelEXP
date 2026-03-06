package it.patric.levelexp.core.service;

import it.patric.levelexp.LevelExpPlugin;
import it.patric.levelexp.api.LevelExpService;
import it.patric.levelexp.api.event.LevelChangedEvent;
import it.patric.levelexp.api.event.LevelUpEvent;
import it.patric.levelexp.api.model.LevelProgressSnapshot;
import it.patric.levelexp.core.domain.LevelCurveCalculator;
import it.patric.levelexp.core.domain.RewardPolicyService;
import it.patric.levelexp.core.model.RewardDefinition;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevelExpServiceImplIntegrationTest {

    private ServerMock server;
    private LevelExpPlugin plugin;
    private LevelExpService service;
    private RewardDispatchService rewardDispatchService;
    private LevelCurveCalculator curveCalculator;

    @BeforeEach
    void setup() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(LevelExpPlugin.class);
        service = plugin.serviceRegistry().levelExpService();
        rewardDispatchService = plugin.serviceRegistry().rewardDispatchService();
        curveCalculator = plugin.serviceRegistry().levelCurveCalculator();
        rewardDispatchService.configure(Map.of(), RewardPolicyService.ReplayPolicy.ONE_TIME);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void shouldReturnNoopSnapshotForInvalidAddRemoveAmount() {
        UUID playerId = UUID.randomUUID();
        service.setPoints(playerId, 250L, "seed");

        LevelProgressSnapshot addNoop = service.addPoints(playerId, 0L, null);
        assertEquals(250L, addNoop.oldPoints());
        assertEquals(250L, addNoop.newPoints());
        assertEquals("noop:invalid-amount", addNoop.reason());

        LevelProgressSnapshot removeNoop = service.removePoints(playerId, -10L, "");
        assertEquals(250L, removeNoop.oldPoints());
        assertEquals(250L, removeNoop.newPoints());
    }

    @Test
    void shouldSetLevelUsingLevelThresholdEvenWhenRecalcFalse() {
        UUID playerId = UUID.randomUUID();
        long expected = curveCalculator.pointsRequiredForLevel(4);

        LevelProgressSnapshot snapshot = service.setLevel(playerId, 4, "set-level", false);

        assertEquals(4, snapshot.newLevel());
        assertEquals(expected, snapshot.newPoints());
    }

    @Test
    void shouldDispatchRewardsForAllTraversedLevels() {
        rewardDispatchService.configure(
                Map.of(
                        2, new RewardDefinition(List.of(), List.of("cb")),
                        3, new RewardDefinition(List.of(), List.of("cb")),
                        4, new RewardDefinition(List.of(), List.of("cb"))
                ),
                RewardPolicyService.ReplayPolicy.ONE_TIME
        );

        List<Integer> rewardedLevels = Collections.synchronizedList(new ArrayList<>());
        service.registerRewardCallback("cb", (playerId, level, snapshot) -> rewardedLevels.add(level));

        UUID playerId = UUID.randomUUID();
        service.setPoints(playerId, curveCalculator.pointsRequiredForLevel(4), "jump");

        assertEquals(3, rewardedLevels.size());
        assertTrue(rewardedLevels.containsAll(Set.of(2, 3, 4)));
    }

    @Test
    void shouldNotReplayOneTimeRewardAfterDownlevel() {
        rewardDispatchService.configure(
                Map.of(2, new RewardDefinition(List.of(), List.of("cb"))),
                RewardPolicyService.ReplayPolicy.ONE_TIME
        );

        AtomicInteger calls = new AtomicInteger(0);
        service.registerRewardCallback("cb", (playerId, level, snapshot) -> calls.incrementAndGet());

        UUID playerId = UUID.randomUUID();
        long level2Threshold = curveCalculator.pointsRequiredForLevel(2);

        service.setPoints(playerId, level2Threshold, "up-1");
        service.setPoints(playerId, 0L, "down");
        service.setPoints(playerId, level2Threshold, "up-2");

        assertEquals(1, calls.get());
    }

    @Test
    void shouldUseOnlyDeclaredCallbacksAndContinueOnFailure() {
        rewardDispatchService.configure(
                Map.of(2, new RewardDefinition(List.of(), List.of("boom", "ok"))),
                RewardPolicyService.ReplayPolicy.ONE_TIME
        );

        AtomicInteger okCalls = new AtomicInteger(0);
        service.registerRewardCallback("boom", (playerId, level, snapshot) -> {
            throw new RuntimeException("forced");
        });
        service.registerRewardCallback("ok", (playerId, level, snapshot) -> okCalls.incrementAndGet());
        service.registerRewardCallback("unused", (playerId, level, snapshot) -> {
            throw new RuntimeException("must not execute");
        });

        UUID playerId = UUID.randomUUID();
        service.setPoints(playerId, curveCalculator.pointsRequiredForLevel(2), "level-up");

        assertEquals(1, okCalls.get());
    }

    @Test
    void shouldDeferAsyncSideEffectsToMainThread() throws Exception {
        rewardDispatchService.configure(Map.of(), RewardPolicyService.ReplayPolicy.ONE_TIME);

        List<String> eventOrder = Collections.synchronizedList(new ArrayList<>());
        EventProbe probe = new EventProbe(eventOrder);
        server.getPluginManager().registerEvents(probe, plugin);

        UUID playerId = UUID.randomUUID();
        long points = curveCalculator.pointsRequiredForLevel(3);

        try (var executor = Executors.newSingleThreadExecutor()) {
            Future<LevelProgressSnapshot> future = executor.submit(() -> service.setPoints(playerId, points, "async"));
            LevelProgressSnapshot snapshot = future.get(5, TimeUnit.SECONDS);
            assertNotNull(snapshot);
            assertEquals(3, snapshot.newLevel());

            assertTrue(eventOrder.isEmpty());
            server.getScheduler().performOneTick();
            assertIterableEquals(List.of("changed", "up"), eventOrder);
        }
    }

    @Test
    void shouldSerializeConcurrentWritesPerPlayer() throws Exception {
        rewardDispatchService.configure(Map.of(), RewardPolicyService.ReplayPolicy.ONE_TIME);

        UUID playerId = UUID.randomUUID();
        int operations = 200;
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(8)) {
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
        server.getScheduler().performOneTick();
    }

    private static final class EventProbe implements Listener {

        private final List<String> order;

        private EventProbe(List<String> order) {
            this.order = order;
        }

        @EventHandler
        public void onChanged(LevelChangedEvent ignored) {
            order.add("changed");
        }

        @EventHandler
        public void onUp(LevelUpEvent ignored) {
            order.add("up");
        }
    }
}
