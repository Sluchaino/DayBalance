package com.example.daybalance.domain.water

import com.example.daybalance.domain.model.WaterEntry
import java.math.BigDecimal
import java.math.RoundingMode

/** Minimum number of completed days with entries required for a recommendation. */
const val MIN_OBSERVATION_DAYS_WITH_DATA = 3

data class ObservationDayTotal(
    val epochDay: Long,
    val totalMl: Long,
)

/**
 * Result of the observation calculation. [averageMl] is present only when at
 * least [MIN_OBSERVATION_DAYS_WITH_DATA] completed days have water entries.
 */
data class ObservationAverage(
    val completedDaysWithData: Int = 0,
    val totalMl: Long = 0,
    val averageMl: Long? = null,
) {
    val hasEnoughData: Boolean
        get() = averageMl != null

    companion object {
        val Empty = ObservationAverage()
    }
}

/**
 * Groups water entries by their stored accounting date and keeps only completed days
 * that belong to the observation period.
 *
 * [firstObservationDayEpochDay] is the first full day after the user chose
 * observation; the day of that choice is intentionally never included.
 * [todayEpochDay] is still in progress and is excluded as well.
 *
 * Days without entries are absent from the result instead of being treated as
 * zero consumption. Several entries on one day are summed.
 */
fun completedObservationDays(
    entries: List<WaterEntry>,
    firstObservationDayEpochDay: Long,
    todayEpochDay: Long,
): List<ObservationDayTotal> {
    if (todayEpochDay <= firstObservationDayEpochDay) {
        return emptyList()
    }

    val totalsByDay = LinkedHashMap<Long, Long>()
    entries.forEach { entry ->
        if (entry.totalVolumeMl <= 0L) {
            return@forEach
        }
        val epochDay = entry.accountingEpochDay
        if (epochDay < firstObservationDayEpochDay || epochDay >= todayEpochDay) {
            return@forEach
        }
        totalsByDay[epochDay] = (totalsByDay[epochDay] ?: 0L) + entry.totalVolumeMl
    }

    return totalsByDay.map { (epochDay, totalMl) ->
        ObservationDayTotal(epochDay = epochDay, totalMl = totalMl)
    }.sortedBy { it.epochDay }
}

/**
 * Average consumption across completed observation days that actually have
 * entries. The value is rounded to a whole milliliter.
 */
fun calculateObservationAverage(
    entries: List<WaterEntry>,
    firstObservationDayEpochDay: Long,
    todayEpochDay: Long,
): ObservationAverage = calculateObservationAverage(
    days = completedObservationDays(
        entries = entries,
        firstObservationDayEpochDay = firstObservationDayEpochDay,
        todayEpochDay = todayEpochDay,
    ),
)

fun calculateObservationAverage(days: List<ObservationDayTotal>): ObservationAverage {
    val daysWithData = days.filter { it.totalMl > 0L }
    if (daysWithData.isEmpty()) {
        return ObservationAverage.Empty
    }

    val totalMl = daysWithData.sumOf { it.totalMl }
    val averageMl = if (daysWithData.size >= MIN_OBSERVATION_DAYS_WITH_DATA) {
        BigDecimal.valueOf(totalMl)
            .divide(BigDecimal.valueOf(daysWithData.size.toLong()), 0, RoundingMode.HALF_UP)
            .toLong()
    } else {
        null
    }

    return ObservationAverage(
        completedDaysWithData = daysWithData.size,
        totalMl = totalMl,
        averageMl = averageMl,
    )
}
