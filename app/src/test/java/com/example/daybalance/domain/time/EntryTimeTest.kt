package com.example.daybalance.domain.time

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class EntryTimeTest {
    private val zone = ZoneId.of("America/New_York")
    private val afterTransitions = Instant.parse("2026-12-01T15:00:00Z")

    @Test
    fun rejectsNonexistentTimesAndAcceptsTimesAfterSpringClockChange() {
        val date = LocalDate.of(2026, 3, 8)
        assertEquals(EntryTime.Invalid, resolveEntryTime(date, "02:30", zone, afterTransitions))
        assertEquals(
            valid("2026-03-08T07:00:00Z"),
            resolveEntryTime(date, "03:00", zone, afterTransitions),
        )
    }

    @Test
    fun pastAmbiguousTimesUseFirstOccurrenceAndAnEditKeepsItsOriginalOffset() {
        val date = LocalDate.of(2026, 11, 1)
        val original = Instant.parse("2026-11-01T06:25:45.123Z").toEpochMilli()
        assertEquals(valid("2026-11-01T05:30:00Z"), resolveEntryTime(date, "01:30", zone, afterTransitions))
        assertEquals(
            valid("2026-11-01T06:30:00Z"),
            resolveEntryTime(date, "01:30", zone, afterTransitions, original),
        )
        assertEquals(
            EntryTime.Valid(original),
            resolveEntryTime(date, "01:25", zone, afterTransitions, original),
        )
    }

    @Test
    fun currentMinuteDuringSecondOccurrenceUsesCurrentOffset() {
        val now = Instant.parse("2026-11-01T06:30:41Z")
        val date = LocalDate.of(2026, 11, 1)
        assertEquals(valid("2026-11-01T06:30:00Z"), resolveEntryTime(date, "01:30", zone, now))
        assertEquals(EntryTime.Future, resolveEntryTime(date, "01:31", zone, now))
    }

    @Test
    fun midnightAndLastMinuteStayInChosenDayAndTwentyFourIsInvalid() {
        val date = LocalDate.of(2026, 11, 1)
        val range = dayRangeFor(date, zone)
        assertEquals(EntryTime.Valid(range.startMillis), resolveEntryTime(date, "00:00", zone, afterTransitions))
        assertEquals(
            EntryTime.Valid(range.endMillisExclusive - 60_000),
            resolveEntryTime(date, "23:59", zone, afterTransitions),
        )
        assertEquals(EntryTime.Invalid, resolveEntryTime(date, "24:00", zone, afterTransitions))
    }

    private fun valid(instant: String) = EntryTime.Valid(Instant.parse(instant).toEpochMilli())
}
