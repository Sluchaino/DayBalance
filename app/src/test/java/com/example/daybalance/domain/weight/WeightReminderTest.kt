package com.example.daybalance.domain.weight

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class WeightReminderTest {
    private val settings = WeightReminderSettings()

    @Test
    fun selectedDayStillAheadThisWeek() {
        val friday = settings.copy(day = DayOfWeek.FRIDAY)
        assertNext(friday, "2026-12-09T10:00Z", "2026-12-11T09:00Z")
    }

    @Test
    fun todayBeforeAndAtTheSelectedTime() {
        assertNext(settings, "2026-12-07T08:59Z", "2026-12-07T09:00Z")
        assertNext(settings, "2026-12-07T09:00Z", "2026-12-07T09:00Z")
    }

    @Test
    fun elapsedTimeOrDayMovesToNextWeek() {
        assertNext(settings, "2026-12-07T09:01Z", "2026-12-14T09:00Z")
        assertNext(settings, "2026-12-08T00:00Z", "2026-12-14T09:00Z")
    }

    @Test
    fun editingTimeOrWeekdayReevaluatesTheNearestOccurrence() {
        assertNext(settings.copy(time = LocalTime.of(13, 45)), "2026-12-07T10:00Z", "2026-12-07T13:45Z")
        assertNext(settings.copy(day = DayOfWeek.WEDNESDAY), "2026-12-07T10:00Z", "2026-12-09T09:00Z")
    }

    @Test
    fun handledWeekIsSkippedEvenAfterChangingTheDay() {
        val monday = ZonedDateTime.parse("2026-12-07T09:00Z")
        val friday = settings.copy(day = DayOfWeek.FRIDAY)
        assertEquals(ZonedDateTime.parse("2026-12-14T09:00Z"), settings.nextOccurrence(monday, monday.toLocalDate()))
        assertEquals(ZonedDateTime.parse("2026-12-18T09:00Z"), friday.nextOccurrence(monday, monday.toLocalDate()))
    }

    @Test
    fun changingZonesPreservesTheConfiguredWallTime() {
        val utc = ZonedDateTime.parse("2026-12-07T07:00Z")
        val moscow = utc.withZoneSameInstant(ZoneId.of("Europe/Moscow"))
        assertEquals(ZonedDateTime.parse("2026-12-07T09:00Z"), settings.nextOccurrence(utc, null))
        assertEquals(ZonedDateTime.parse("2026-12-14T09:00+03:00[Europe/Moscow]"), settings.nextOccurrence(moscow, null))
    }

    @Test
    fun springGapMovesOnlyThatOccurrenceForward() {
        val sunday = settings.copy(day = DayOfWeek.SUNDAY, time = LocalTime.of(2, 30))
        assertNext(sunday, "2026-03-29T01:00+01:00[Europe/Berlin]", "2026-03-29T03:30+02:00[Europe/Berlin]")
        assertNext(sunday, "2026-03-29T03:31+02:00[Europe/Berlin]", "2026-04-05T02:30+02:00[Europe/Berlin]")
    }

    @Test
    fun autumnOverlapUsesTheFirstOffsetAndKeepsNextWeeksWallTime() {
        val sunday = settings.copy(day = DayOfWeek.SUNDAY, time = LocalTime.of(2, 30))
        assertNext(sunday, "2026-10-25T01:00+02:00[Europe/Berlin]", "2026-10-25T02:30+02:00[Europe/Berlin]")
        assertNext(sunday, "2026-10-25T02:00+01:00[Europe/Berlin]", "2026-11-01T02:30+01:00[Europe/Berlin]")
    }

    private fun assertNext(config: WeightReminderSettings, now: String, expected: String) {
        assertEquals(ZonedDateTime.parse(expected), config.nextOccurrence(ZonedDateTime.parse(now), null))
    }
}
