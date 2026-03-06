package it.patric.levelexp.core.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevelStateResolverTest {

    @Test
    void shouldResolveLevelAndProgressFromPoints() {
        LevelCurveCalculator calculator = new LevelCurveCalculator(100L, 2.0D);
        LevelStateResolver resolver = new LevelStateResolver(calculator, 0);

        LevelStateResolver.ResolvedState state = resolver.resolve(150L);

        assertEquals(2, state.level());
        assertEquals(50L, state.pointsIntoLevel());
        assertEquals(200L, state.pointsToNextLevel());
        assertTrue(state.progressPct() > 0.0D);
    }

    @Test
    void shouldAllowLevelDownByPointsReduction() {
        LevelCurveCalculator calculator = new LevelCurveCalculator(100L, 2.0D);
        LevelStateResolver resolver = new LevelStateResolver(calculator, 0);

        LevelStateResolver.ResolvedState high = resolver.resolve(350L);
        LevelStateResolver.ResolvedState low = resolver.resolve(90L);

        assertTrue(high.level() > low.level());
        assertEquals(1, low.level());
    }

    @Test
    void shouldRespectMaxLevelCap() {
        LevelCurveCalculator calculator = new LevelCurveCalculator(100L, 2.0D);
        LevelStateResolver resolver = new LevelStateResolver(calculator, 3);

        LevelStateResolver.ResolvedState state = resolver.resolve(10_000L);

        assertEquals(3, state.level());
        assertEquals(0L, state.pointsToNextLevel());
        assertEquals(1.0D, state.progressPct());
    }
}
