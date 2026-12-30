package ir.rakhsh.dl.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedEstimatorTest {
    @Test
    fun firstSampleIsZeroAndSecondReportsSpeed() {
        val estimator = SpeedEstimator()
        assertEquals(0L, estimator.update(0, 1_000))
        // 300 KB in half a second is 600 KB/s.
        assertEquals(600_000L, estimator.update(300_000, 1_500))
    }

    @Test
    fun smoothingFollowsAConstantRate() {
        val estimator = SpeedEstimator()
        estimator.update(0, 0)
        var speed = 0L
        for (i in 1..10) {
            speed = estimator.update(i * 100_000L, i * 1_000L)
        }
        // After ten identical ticks the moving average has converged to the true rate.
        assertTrue("expected near 100000 but was $speed", kotlin.math.abs(speed - 100_000L) < 5_000L)
    }

    @Test
    fun stalledCounterDoesNotFlashToZeroImmediately() {
        val estimator = SpeedEstimator()
        estimator.update(0, 0)
        estimator.update(1_000_000, 1_000)
        val duringStall = estimator.update(1_000_000, 2_000)
        assertTrue("speed should stay positive briefly, was $duringStall", duringStall > 0)
    }

    @Test
    fun resetForgetsPreviousSample() {
        val estimator = SpeedEstimator()
        estimator.update(0, 0)
        estimator.update(500_000, 1_000)
        estimator.reset()
        assertEquals(0L, estimator.update(10_000, 2_000))
        assertEquals(20_000L, estimator.update(30_000, 3_000))
    }

    @Test
    fun counterGoingBackwardsIsTreatedAsStall() {
        val estimator = SpeedEstimator()
        estimator.update(0, 0)
        estimator.update(1_000_000, 1_000)
        val after = estimator.update(200_000, 2_000)
        assertTrue(after >= 0)
    }
}
