package me.dartcv.nuke.feature.other

import org.junit.Assert.assertEquals
import org.junit.Test

class StepsTest {
    @Test fun stepsAreMultiplied() {
        assertEquals(12_000L, Steps.changed(6_000, 200, 0))
        assertEquals(6_000L, Steps.changed(6_000, 100, 0))
    }

    @Test fun theyStayWithinTheLimits() {
        assertEquals(8_000L, Steps.changed(3_000, 200, 8_000))
        assertEquals(98_800L, Steps.changed(60_000, 10_000, 0))
        assertEquals("what the sensor says is never cut", 120_000L, Steps.changed(120_000, 200, 0))
    }

    @Test fun beforeTheFirstStepThereAreNoneUnlessTheUserWantsThem() {
        assertEquals(-1L, Steps.changed(-1, 200, 0))
        assertEquals(5_000L, Steps.changed(-1, 200, 5_000))
    }
}
