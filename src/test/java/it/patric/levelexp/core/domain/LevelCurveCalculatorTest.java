package it.patric.levelexp.core.domain;

import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LevelCurveCalculatorTest {

    @Test
    void shouldProduceIncreasingExponentialSteps() {
        LevelCurveCalculator calculator = new LevelCurveCalculator(100L, 1.20D);

        long step1 = calculator.pointsRequiredToAdvanceFrom(1);
        long step2 = calculator.pointsRequiredToAdvanceFrom(2);
        long step3 = calculator.pointsRequiredToAdvanceFrom(3);

        assertEquals(100L, step1);
        assertTrue(step2 > step1);
        assertTrue(step3 > step2);
    }

    @Test
    void shouldComputeCumulativeThresholdForLevel() {
        LevelCurveCalculator calculator = new LevelCurveCalculator(100L, 1.50D);

        long level1 = calculator.pointsRequiredForLevel(1);
        long level2 = calculator.pointsRequiredForLevel(2);
        long level3 = calculator.pointsRequiredForLevel(3);

        assertEquals(0L, level1);
        assertEquals(100L, level2);
        assertTrue(level3 > level2);
    }

    @Test
    void shouldApplyValidThresholdOverrides() {
        LevelCurveCalculator calculator = new LevelCurveCalculator(
                100L,
                2.0D,
                Map.of(3, 450L)
        );

        assertEquals(0L, calculator.pointsRequiredForLevel(1));
        assertEquals(100L, calculator.pointsRequiredForLevel(2));
        assertEquals(450L, calculator.pointsRequiredForLevel(3));
        assertEquals(850L, calculator.pointsRequiredForLevel(4));
    }

    @Test
    void shouldFallbackWhenOverrideIsNotMonotonic() {
        LevelCurveCalculator calculator = new LevelCurveCalculator(
                100L,
                2.0D,
                Map.of(2, 150L, 3, 120L)
        );

        assertEquals(150L, calculator.pointsRequiredForLevel(2));
        assertEquals(350L, calculator.pointsRequiredForLevel(3));
    }

    @Test
    void shouldUsePiecewiseCurveWithContinuityAfterLevel50() {
        LevelCurveCalculator calculator = new LevelCurveCalculator(
                100L,
                1.20D,
                Map.of(),
                new LevelCurveCalculator.PiecewiseSettings(true, 50, 1.11D)
        );

        long advance49 = calculator.defaultPointsRequiredToAdvanceFrom(49);
        long advance50 = calculator.defaultPointsRequiredToAdvanceFrom(50);
        long advance51 = calculator.defaultPointsRequiredToAdvanceFrom(51);

        assertTrue(advance50 > advance49);
        assertEquals(Math.round(advance50 * 1.11D), advance51);
    }

    @Test
    void overridesShouldStillTakePriorityWithPiecewiseCurve() {
        LevelCurveCalculator calculator = new LevelCurveCalculator(
                100L,
                1.20D,
                Map.of(55, 9_999_999L),
                new LevelCurveCalculator.PiecewiseSettings(true, 50, 1.11D)
        );

        assertEquals(9_999_999L, calculator.pointsRequiredForLevel(55));
        assertTrue(calculator.pointsRequiredForLevel(56) > calculator.pointsRequiredForLevel(55));
    }
}
