package com.example.daybalance.domain.weight

import com.example.daybalance.domain.model.WeightEntry
import com.example.daybalance.domain.statistics.HistoryPeriod
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters.previousOrSame
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

internal typealias WeightPeriod = HistoryPeriod

internal data class WeeklyWeightStatistics(
    val currentCount: Int,
    val previousCount: Int,
    val currentAverageGrams: Int?,
    val previousAverageGrams: Int?,
    val differenceGrams: Int?,
)

internal data class WeightWeek(val monday: LocalDate, val totalGrams: Long = 0, val count: Int = 0) {
    val sunday: LocalDate get() = monday.plusDays(6)
    val averageGrams: Double? get() = if (count > 0) totalGrams.toDouble() / count else null
    val displayAverageGrams: Int? get() = if (count > 0) roundToHundredGrams(totalGrams, count.toLong()) else null
}

internal data class WeightChartPoint(val id: Long, val date: LocalDate, val grams: Double)

internal class WeightChartSeries(val points: List<WeightChartPoint>) {
    private val lowest = points.minOfOrNull(WeightChartPoint::grams) ?: 0.0
    private val highest = points.maxOfOrNull(WeightChartPoint::grams) ?: 0.0
    private val padding = if (lowest == highest) 500 else 0
    val minimumGrams = (floor((lowest - padding) / 100) * 100).coerceAtLeast(0.0)
    val maximumGrams = ceil((highest + padding) / 100) * 100
}

/** Room supplies one measurement per date, in ascending calendar-date order. */
internal class WeightAnalytics(private val entries: List<WeightEntry>, private val today: LocalDate) {
    val initialGrams = entries.firstOrNull()?.weightGrams
    val latestGrams = entries.lastOrNull()?.weightGrams
    val changeGrams = if (initialGrams != null && latestGrams != null) latestGrams - initialGrams else null

    private val monday = today.weekStart()
    private val weeks = buildMap<LocalDate, WeightWeek> {
        for (entry in this@WeightAnalytics.entries) {
            if (entry.measurementDate > today) break
            val start = entry.measurementDate.weekStart()
            val week = get(start) ?: WeightWeek(start)
            put(start, week.copy(totalGrams = week.totalGrams + entry.weightGrams, count = week.count + 1))
        }
    }

    val statistics = weeklyWeightStatistics(weeks[monday], weeks[monday.minusWeeks(1)])

    fun measurements(period: WeightPeriod) = measurementsForPeriod(entries, today, period)

    /** Include the entire first week even when the period starts midweek. */
    fun weeks(period: WeightPeriod): List<WeightWeek> {
        val firstDate = period.days?.let { today.minusDays(it - 1) }
            ?: entries.firstOrNull()?.measurementDate
            ?: return emptyList()
        val firstMonday = firstDate.weekStart()
        return buildList {
            var start = monday
            while (start >= firstMonday) {
                add(weeks[start] ?: WeightWeek(start))
                start = start.minusWeeks(1)
            }
        }
    }
}

private fun LocalDate.weekStart() = with(previousOrSame(DayOfWeek.MONDAY))

private fun weeklyWeightStatistics(current: WeightWeek?, previous: WeightWeek?) = WeeklyWeightStatistics(
    currentCount = current?.count ?: 0,
    previousCount = previous?.count ?: 0,
    currentAverageGrams = current?.displayAverageGrams,
    previousAverageGrams = previous?.displayAverageGrams,
    differenceGrams = if (current != null && previous != null) {
        // Subtract the exact means before rounding the difference.
        roundToHundredGrams(
            current.totalGrams * previous.count - previous.totalGrams * current.count,
            current.count.toLong() * previous.count,
        )
    } else null,
)

private fun roundToHundredGrams(numerator: Long, denominator: Long): Int {
    val step = denominator * 100
    val magnitude = ((abs(numerator) + step / 2) / step * 100).toInt()
    return if (numerator < 0) -magnitude else magnitude
}

/** Room supplies the measurements in ascending calendar-date order. */
internal fun measurementsForPeriod(
    ordered: List<WeightEntry>,
    today: LocalDate,
    period: WeightPeriod,
): List<WeightEntry> {
    val days = period.days ?: return ordered
    val first = ordered.binarySearchBy(today.minusDays(days - 1), selector = WeightEntry::measurementDate)
    val last = ordered.binarySearchBy(today, selector = WeightEntry::measurementDate)
    return ordered.subList(
        if (first >= 0) first else -first - 1,
        if (last >= 0) last + 1 else -last - 1,
    )
}
