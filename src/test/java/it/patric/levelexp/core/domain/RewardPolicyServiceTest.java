package it.patric.levelexp.core.domain;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RewardPolicyServiceTest {

    @Test
    void shouldDispatchOnlyOnceWithOneTimePolicy() {
        RewardPolicyService service = new RewardPolicyService();
        UUID player = UUID.randomUUID();

        assertTrue(service.shouldDispatch(player, 5, RewardPolicyService.ReplayPolicy.ONE_TIME));
        service.markAwarded(player, 5);
        assertFalse(service.shouldDispatch(player, 5, RewardPolicyService.ReplayPolicy.ONE_TIME));
    }

    @Test
    void shouldAlwaysDispatchWithAlwaysPolicy() {
        RewardPolicyService service = new RewardPolicyService();
        UUID player = UUID.randomUUID();

        service.markAwarded(player, 7);
        assertTrue(service.shouldDispatch(player, 7, RewardPolicyService.ReplayPolicy.ALWAYS));
    }
}
