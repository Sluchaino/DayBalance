package com.example.daybalance.domain.water

import com.example.daybalance.domain.model.WaterEntry
import com.example.daybalance.domain.model.WaterInputType
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObservationAverageTest {
    private val zone = ZoneId.of("Europe/Moscow")

    @Test
    fun noCompletedDaysMeanNoAverage() {
        val result = averageOfEntries(
            entries = emptyList(),
            firstDay = 17,
            today = 17,
        )

        assertEquals(0, result.completedDaysWithData)
        assertEquals(0L, result.totalMl)
        assertNull(result.averageMl)
        assertFalse(result.hasEnoughData)
    }

    @Test
    fun threeCompletedDaysAreAveraged() {
        val days = listOf(
            day(14, 800),
            day(15, 1_000),
            day(16, 900),
        )

        val result = average(days)

        assertEquals(3, result.completedDaysWithData)
        assertEquals(2_700L, result.totalMl)
        assertEquals(900L, result.averageMl)
        assertTrue(result.hasEnoughData)
    }

    @Test
    fun fourToSevenDaysAreAveraged() {
        val days = listOf(
            day(10, 500),
            day(11, 700),
            day(12, 600),
            day(13, 800),
            day(14, 1_000),
            day(15, 900),
            day(16, 750),
        )

        val result = average(days, firstDay = 10)

        assertEquals(7, result.completedDaysWithData)
        assertEquals(5_250L, result.totalMl)
        assertEquals(750L, result.averageMl)
    }

    @Test
    fun dayWithoutEntriesIsNotCountedAsZero() {
        val days = listOf(
            day(13, 800),
            // 14 November has no entries at all.
            day(15, 1_000),
            day(16, 900),
        )

        val result = average(days, firstDay = 13)

        assertEquals(3, result.completedDaysWithData)
        assertEquals(2_700L, result.totalMl)
        assertEquals(900L, result.averageMl)
    }

    @Test
    fun severalEntriesOnOneDayAreSummed() {
        val entries = listOf(
            entry(14, 8, 0, 350),
            entry(14, 12, 0, 250),
            entry(14, 18, 0, 200),
            entry(15, 8, 0, 1_000),
            entry(16, 8, 0, 900),
        )

        val result = averageOfEntries(
            entries = entries,
            firstDay = 14,
        )

        assertEquals(3, result.completedDaysWithData)
        assertEquals(2_700L, result.totalMl)
        assertEquals(900L, result.averageMl)
    }

    @Test
    fun currentIncompleteDayIsExcluded() {
        val entries = listOf(
            entry(14, 8, 0, 800),
            entry(15, 8, 0, 1_000),
            entry(16, 8, 0, 900),
            entry(17, 8, 0, 2_000),
        )

        val result = averageOfEntries(
            entries = entries,
            firstDay = 14,
        )

        assertEquals(3, result.completedDaysWithData)
        assertEquals(2_700L, result.totalMl)
        assertEquals(900L, result.averageMl)
    }

    @Test
    fun daysBeforeObservationStartAreExcluded() {
        val entries = listOf(
            entry(12, 8, 0, 100),
            entry(13, 8, 0, 200),
            entry(14, 8, 0, 800),
            entry(15, 8, 0, 1_000),
            entry(16, 8, 0, 900),
        )

        val result = averageOfEntries(
            entries = entries,
            firstDay = 14,
        )

        assertEquals(3, result.completedDaysWithData)
        assertEquals(2_700L, result.totalMl)
        assertEquals(900L, result.averageMl)
    }

    @Test
    fun fewerThanThreeCompletedDaysKeepObservationRunning() {
        val result = average(
            days = listOf(
                day(15, 1_000),
                day(16, 900),
            ),
            firstDay = 15,
        )

        assertEquals(2, result.completedDaysWithData)
        assertEquals(1_900L, result.totalMl)
        assertNull(result.averageMl)
        assertFalse(result.hasEnoughData)
    }

    @Test
    fun averageIsRoundedToWholeMilliliters() {
        val down = average(
            days = listOf(day(14, 333), day(15, 333), day(16, 334)),
            firstDay = 14,
        )
        assertEquals(333L, down.averageMl)

        val up = average(
            days = listOf(day(14, 333), day(15, 333), day(16, 335)),
            firstDay = 14,
        )
        assertEquals(334L, up.averageMl)
    }

    @Test
    fun entriesAreGroupedByLocalTimeZone() {
        // 23:30 UTC is already the next local day in Moscow.
        val utcEntry = WaterEntry(
            id = 1,
            inputType = WaterInputType.ML,
            quantity = 500,
            unitVolumeMl = 1,
            totalVolumeMl = 500,
            occurredAt = java.time.Instant.parse("2026-11-16T23:30:00Z").toEpochMilli(),
            createdAt = 0,
            zoneId = "Europe/Moscow",
            accountingEpochDay = date(17).toEpochDay(),
        )

        val moscowDays = completedObservationDays(
            entries = listOf(utcEntry),
            firstObservationDayEpochDay = date(17).toEpochDay(),
            todayEpochDay = date(18).toEpochDay(),
        )
        val utcDays = completedObservationDays(
            entries = listOf(utcEntry.copy(zoneId = "UTC", accountingEpochDay = date(16).toEpochDay())),
            firstObservationDayEpochDay = date(17).toEpochDay(),
            todayEpochDay = date(18).toEpochDay(),
        )

        assertEquals(1, moscowDays.size)
        assertEquals(500L, moscowDays.single().totalMl)
        assertTrue(utcDays.isEmpty())
    }

    @Test
    fun entryAtLocalMidnightBelongsToTheNewDay() {
        val beforeMidnight = entry(
            date = date(16),
            hour = 23,
            minute = 59,
            ml = 100,
        ).copy(
            occurredAt = date(17).atStartOfDay(zone).toInstant().toEpochMilli() - 1L,
        )
        val atMidnight = entry(
            date = date(17),
            hour = 0,
            minute = 0,
            ml = 200,
        )

        val result = averageOfEntries(
            entries = listOf(beforeMidnight, atMidnight),
            firstDay = 17,
            today = 18,
        )

        assertEquals(1, result.completedDaysWithData)
        assertEquals(200L, result.totalMl)
        assertNull(result.averageMl)
    }

    @Test
    fun zeroVolumeEntryDoesNotCreateADayWithData() {
        val entries = listOf(
            entry(14, 8, 0, 0),
            entry(15, 8, 0, 800),
            entry(16, 8, 0, 1_000),
        )

        val result = averageOfEntries(
            entries = entries,
            firstDay = 14,
        )

        assertEquals(2, result.completedDaysWithData)
        assertNull(result.averageMl)
    }

    private fun averageOfEntries(
        entries: List<WaterEntry>,
        firstDay: Int,
        today: Int = 17,
    ): ObservationAverage = calculateObservationAverage(
        entries = entries,
        firstObservationDayEpochDay = date(firstDay).toEpochDay(),
        todayEpochDay = date(today).toEpochDay(),
    )

    private fun average(
        days: List<Pair<Int, Long>>,
        firstDay: Int = 14,
        today: Int = 17,
    ): ObservationAverage = averageOfEntries(
        entries = days.map { (dayOfMonth, ml) ->
            entry(dayOfMonth, 12, 0, ml)
        },
        firstDay = firstDay,
        today = today,
    )

    private fun day(dayOfMonth: Int, ml: Long): Pair<Int, Long> = dayOfMonth to ml

    private fun entry(
        day: Int,
        hour: Int,
        minute: Int,
        ml: Long,
    ): WaterEntry = entry(date(day), hour, minute, ml)

    private fun entry(
        date: LocalDate,
        hour: Int,
        minute: Int,
        ml: Long,
    ): WaterEntry {
        val millis = date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
        return WaterEntry(
            id = 0,
            inputType = WaterInputType.ML,
            quantity = ml,
            unitVolumeMl = 1,
            totalVolumeMl = ml,
            occurredAt = millis,
            createdAt = millis,
            zoneId = zone.id,
            accountingEpochDay = date.toEpochDay(),
        )
    }

    private fun date(dayOfMonth: Int): LocalDate =
        LocalDate.of(2026, 11, dayOfMonth)
}
