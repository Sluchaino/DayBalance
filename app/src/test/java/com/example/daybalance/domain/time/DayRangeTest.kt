package com.example.daybalance.domain.time

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DayRangeTest {
    private val zone = ZoneId.of("Europe/Moscow")

    @Test
    fun currentDayRange_usesLocalMidnight() {
        val clock = Clock.fixed(Instant.parse("2026-11-17T09:15:00Z"), zone)

        val range = currentDayRange(clock)

        assertEquals(Instant.parse("2026-11-16T21:00:00Z").toEpochMilli(), range.startMillis)
        assertEquals(Instant.parse("2026-11-17T21:00:00Z").toEpochMilli(), range.endMillisExclusive)
    }

    @Test
    fun midnightBelongsToNewDayAndPreviousMillisecondDoesNot() {
        val midnight = Instant.parse("2026-11-16T21:00:00Z").toEpochMilli()
        val clock = Clock.fixed(Instant.ofEpochMilli(midnight), zone)

        val range = currentDayRange(clock)

        assertEquals(midnight, range.startMillis)
        assertTrue(range.contains(midnight))
        assertFalse(range.contains(midnight - 1))
        assertFalse(range.contains(range.endMillisExclusive))
    }

    @Test
    fun nextMidnightStartsANewRange() {
        val beforeMidnight = currentDayRange(
            Clock.fixed(Instant.parse("2026-11-17T20:59:59.999Z"), zone),
        )
        val atMidnight = currentDayRange(
            Clock.fixed(Instant.parse("2026-11-17T21:00:00Z"), zone),
        )

        assertNotEquals(beforeMidnight.startMillis, atMidnight.startMillis)
        assertEquals(beforeMidnight.endMillisExclusive, atMidnight.startMillis)
        assertFalse(beforeMidnight.contains(atMidnight.startMillis))
        assertTrue(atMidnight.contains(atMidnight.startMillis))
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun currentDayFlowEmitsTheNextDayAtMidnightWithoutResubscribing() = runTest {
        val beforeMidnight = Instant.parse("2026-11-17T20:59:59.999Z")
        val scheduler = testScheduler
        val clock = object : Clock() {
            override fun getZone(): ZoneId = this@DayRangeTest.zone
            override fun withZone(zone: ZoneId): Clock = Clock.fixed(instant(), zone)
            override fun instant(): Instant = beforeMidnight.plusMillis(scheduler.currentTime)
        }

        assertEquals(
            listOf(
                dayRangeFor(LocalDate.of(2026, 11, 17), zone),
                dayRangeFor(LocalDate.of(2026, 11, 18), zone),
            ),
            currentDayRangeFlow(clock).take(2).toList(),
        )
    }

    @Test
    fun localDayRespectsDaylightSavingTimeTransitions() {
        val berlin = ZoneId.of("Europe/Berlin")

        val springForward = dayRangeFor(LocalDate.of(2026, 3, 29), berlin)
        val fallBack = dayRangeFor(LocalDate.of(2026, 10, 25), berlin)

        assertEquals(23 * HOUR, springForward.endMillisExclusive - springForward.startMillis)
        assertEquals(25 * HOUR, fallBack.endMillisExclusive - fallBack.startMillis)
        assertEquals(Instant.parse("2026-03-28T23:00:00Z").toEpochMilli(), springForward.startMillis)
        assertEquals(Instant.parse("2026-10-24T22:00:00Z").toEpochMilli(), fallBack.startMillis)
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun activeDayResetsImmediatelyAfterZoneTimeOrResumeSignal() = runTest {
        var instant = Instant.parse("2026-11-17T23:30:00Z")
        var deviceZone = ZoneId.of("UTC")
        val clock = object : Clock() {
            override fun getZone(): ZoneId = deviceZone
            override fun withZone(zone: ZoneId): Clock = fixed(instant, zone)
            override fun instant(): Instant = instant
        }
        val revision = MutableStateFlow(0)
        val seen = mutableListOf<DayRange>()
        backgroundScope.launch { currentDayRangeFlow(clock, revision.map { Unit }).toList(seen) }
        runCurrent()

        deviceZone = zone
        revision.value++
        runCurrent()
        instant = instant.minusSeconds(2 * 86_400L)
        revision.value++
        runCurrent()
        instant = instant.plusSeconds(5 * 86_400L)
        revision.value++
        runCurrent()

        assertEquals(
            listOf(
                dayRangeFor(LocalDate.of(2026, 11, 17), ZoneId.of("UTC")),
                dayRangeFor(LocalDate.of(2026, 11, 18), zone),
                dayRangeFor(LocalDate.of(2026, 11, 16), zone),
                dayRangeFor(LocalDate.of(2026, 11, 21), zone),
            ),
            seen,
        )
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
