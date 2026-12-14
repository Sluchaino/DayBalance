package com.example.daybalance.domain.water

/**
 * The full current daily goal, expressed as full glasses
 * and the approximate number of sips needed for the rest.
 */
data class WaterGoalHint(
    val glasses: Long,
    val sips: Long,
)

/**
 * Splits the daily goal into whole glasses and sips for the remainder.
 *
 * Sips are rounded up so that the hint never understates the goal.
 * Both parts are calculated with integer arithmetic and cannot overflow: the sip
 * count is derived from a remainder smaller than the glass volume, and division is
 * performed before any addition.
 *
 * Returns `null` when there is no positive goal or the unit volumes are invalid,
 * so the UI never shows a zero hint, a misleading hint, or divides by zero.
 */
fun calculateWaterGoalHint(
    goalMl: Long?,
    glassVolumeMl: Int,
    sipVolumeMl: Int,
): WaterGoalHint? {
    if (goalMl == null || goalMl <= 0L) {
        return null
    }
    if (glassVolumeMl <= 0 || sipVolumeMl <= 0) {
        return null
    }

    val glassMl = glassVolumeMl.toLong()
    val sipMl = sipVolumeMl.toLong()
    val glasses = goalMl / glassMl
    val remainderMl = goalMl % glassMl
    val sips = if (remainderMl == 0L) {
        0L
    } else {
        remainderMl / sipMl + if (remainderMl % sipMl == 0L) 0L else 1L
    }

    return WaterGoalHint(
        glasses = glasses,
        sips = sips,
    )
}
