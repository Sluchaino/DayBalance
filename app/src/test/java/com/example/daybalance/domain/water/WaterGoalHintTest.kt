package com.example.daybalance.domain.water

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WaterGoalHintTest {
    @Test
    fun fullGoalExamplesAreSplitIntoGlassesAndSips() {
        assertEquals(WaterGoalHint(2, 15), hint(1_000, 350, 20))
        assertEquals(WaterGoalHint(2, 0), hint(700, 350, 20))
        assertEquals(WaterGoalHint(0, 5), hint(100, 350, 20))
        assertEquals(WaterGoalHint(1, 1), hint(360, 350, 20))
        assertEquals(WaterGoalHint(2, 8), hint(1_000, 400, 25))
        assertEquals(WaterGoalHint(1, 1), hint(351, 350, 20))
    }

    @Test
    fun additionalExamplesAreCalculatedCorrectly() {
        assertEquals(WaterGoalHint(2, 1), hint(701, 350, 20))
        assertEquals(WaterGoalHint(1, 8), hint(500, 350, 20))
        assertEquals(WaterGoalHint(0, 3), hint(50, 350, 20))
    }

    @Test
    fun onlyTheRemainingVolumeIsSplit() {
        assertEquals(WaterGoalHint(0, 13), hint(250, 350, 20))
        assertEquals(WaterGoalHint(1, 15), hint(640, 350, 20))
        assertEquals(WaterGoalHint(0, 17), hint(340, 350, 20))
    }

    @Test
    fun noRemainingVolumeProducesNoHint() {
        assertNull(calculateWaterGoalHint(goalMl = null, glassVolumeMl = 350, sipVolumeMl = 20))
        assertNull(calculateWaterGoalHint(goalMl = 0, glassVolumeMl = 350, sipVolumeMl = 20))
        assertNull(calculateWaterGoalHint(goalMl = -1_000, glassVolumeMl = 350, sipVolumeMl = 20))
    }

    @Test
    fun invalidUnitVolumesProduceNoHintInsteadOfDivisionByZero() {
        assertNull(calculateWaterGoalHint(goalMl = 1_000, glassVolumeMl = 0, sipVolumeMl = 20))
        assertNull(calculateWaterGoalHint(goalMl = 1_000, glassVolumeMl = -350, sipVolumeMl = 20))
        assertNull(calculateWaterGoalHint(goalMl = 1_000, glassVolumeMl = 350, sipVolumeMl = 0))
        assertNull(calculateWaterGoalHint(goalMl = 1_000, glassVolumeMl = 350, sipVolumeMl = -20))
    }

    @Test
    fun minimumAllowedVolumesProduceOnlyTheNonZeroPart() {
        assertEquals(WaterGoalHint(1, 0), hint(1, MIN_GLASS_VOLUME_ML, MIN_SIP_VOLUME_ML))
        assertEquals(WaterGoalHint(0, 1), hint(1, MAX_GLASS_VOLUME_ML, MIN_SIP_VOLUME_ML))
        assertEquals(
            WaterGoalHint(1, 1),
            hint(MAX_GLASS_VOLUME_ML + 1L, MAX_GLASS_VOLUME_ML, MIN_SIP_VOLUME_ML),
        )
    }

    @Test
    fun largeRemainingVolumeDoesNotOverflow() {
        assertEquals(
            WaterGoalHint(Long.MAX_VALUE, 0),
            hint(Long.MAX_VALUE, MIN_GLASS_VOLUME_ML, MIN_SIP_VOLUME_ML),
        )

        assertEquals(
            WaterGoalHint(4_611_686_018_427_387, 10),
            hint(Long.MAX_VALUE, MAX_GLASS_VOLUME_ML, MAX_SIP_VOLUME_ML),
        )
    }

    @Test
    fun sipsRoundUpOnlyTheRemainder() {
        assertEquals(WaterGoalHint(0, 1), hint(1, 350, 20))
        assertEquals(WaterGoalHint(0, 2), hint(21, 350, 20))
        assertEquals(WaterGoalHint(0, 2), hint(40, 350, 20))
        assertEquals(WaterGoalHint(1, 1), hint(370, 350, 20))
        assertEquals(WaterGoalHint(1, 0), hint(350, 350, 20))
    }

    private fun hint(remainingMl: Long, glassVolumeMl: Int, sipVolumeMl: Int): WaterGoalHint =
        calculateWaterGoalHint(
            goalMl = remainingMl,
            glassVolumeMl = glassVolumeMl,
            sipVolumeMl = sipVolumeMl,
        )!!
}
