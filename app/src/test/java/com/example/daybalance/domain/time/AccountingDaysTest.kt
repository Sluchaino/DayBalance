package com.example.daybalance.domain.time

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountingDaysTest {
    private val zone = ZoneOffset.UTC
    private val date = LocalDate.of(2026, 12, 10)
    private val morning = LocalTime.of(4, 0)

    @Test
    fun includesTheBoundaryForMidnightMorningNoonAndLastMinute() {
        for (time in listOf(LocalTime.MIDNIGHT, morning, LocalTime.NOON, LocalTime.of(23, 59))) {
            val days = schedule(date.minusDays(1), time, zone)
            val boundary = accountingBoundary(date, time, zone)
            assertEquals(date.minusDays(1), days.dayAt(boundary.minusSeconds(60), zone).range.date)
            assertEquals(date, days.dayAt(boundary, zone).range.date)
            assertEquals(date, days.dayAt(boundary.plusSeconds(60), zone).range.date)
        }
    }

    @Test
    fun changingAfterTheNewTimeExtendsTodayUntilTomorrowAtThatTime() {
        val now = Instant.parse("2026-12-10T12:00:00Z")
        val old = AccountingDays()
        val changed = old.changeTime(now, morning, zone)
        val transition = Instant.parse("2026-12-11T04:00:00Z")
        assertEquals(transition, changed.pending?.start)
        assertEquals(old.dayFor(date.minusDays(1), zone), changed.dayFor(date.minusDays(1), zone))
        assertEquals(date, changed.dayAt(transition.minusMillis(1), zone).range.date)
        assertEquals(date.plusDays(1), changed.dayAt(transition, zone).range.date)
        assertFalse(changed.dayAt(now, zone).range.contains(transition.toEpochMilli()))
    }

    @Test
    fun sameDateTransitionAndReplacementKeepOnePeriodPerAccountingDate() {
        val now = Instant.parse("2026-12-10T01:00:00Z")
        val first = AccountingDays().changeTime(now, morning, zone)
        val replacement = first.changeTime(now.plusSeconds(3600), LocalTime.NOON, zone)
        val transition = Instant.parse("2026-12-10T12:00:00Z")
        assertEquals(first.rules, replacement.rules)
        assertEquals(date, replacement.dayAt(first.pending!!.start, zone).range.date)
        assertEquals(transition, replacement.pending?.start)
        assertEquals(date.plusDays(1), replacement.dayAt(transition, zone).range.date)
        assertEquals(
            Instant.parse("2026-12-11T12:00:00Z").toEpochMilli(),
            replacement.dayFor(date.plusDays(1), zone).range.endMillisExclusive,
        )
    }

    @Test
    fun movingUpcomingBoundaryAfterThePreviousMidnightKeepsTheOriginalDate() {
        val first = AccountingDays().changeTime(Instant.parse("2026-12-10T20:00:00Z"), morning, zone)
        val now = Instant.parse("2026-12-11T02:00:00Z")
        val replacement = first.changeTime(now, LocalTime.MIDNIGHT, zone)
        assertEquals(date, replacement.dayAt(now, zone).range.date)
        assertEquals(Instant.parse("2026-12-12T00:00:00Z"), replacement.pending?.start)
        assertEquals(date.plusDays(1), replacement.dayAt(replacement.pending!!.start, zone).range.date)
    }

    @Test
    fun advancesAcrossMonthAndYearAfterSeveralMissedPeriods() {
        val first = AccountingDays().changeTime(Instant.parse("2026-12-30T16:00:00Z"), morning, zone)
        val returned = Instant.parse("2027-01-04T03:59:00Z")
        val restored = first.reconcile(returned, zone)
        assertEquals(LocalDate.of(2027, 1, 3), restored.dayAt(returned, zone).range.date)
        assertEquals(LocalDate.of(2027, 1, 4), restored.dayAt(returned.plusSeconds(60), zone).range.date)
        assertEquals(first.dayAt(returned, zone), restored.dayAt(returned, zone))
        assertEquals(first.dayFor(LocalDate.of(2026, 12, 30), zone), restored.dayFor(LocalDate.of(2026, 12, 30), zone))
    }

    @Test
    fun daylightSavingGapStartsAtFirstValidTimeAndOverlapUsesEarlierOffset() {
        val newYork = ZoneId.of("America/New_York")
        val springDate = LocalDate.of(2026, 3, 8)
        val spring = schedule(springDate.minusDays(1), LocalTime.of(2, 30), newYork)
        val gapEnd = Instant.parse("2026-03-08T07:00:00Z")
        assertEquals(springDate.minusDays(1), spring.dayAt(gapEnd.minusMillis(1), newYork).range.date)
        assertEquals(springDate, spring.dayAt(gapEnd, newYork).range.date)
        val springRange = spring.dayFor(springDate, newYork).range
        assertEquals(Duration.ofHours(23).plusMinutes(30).toMillis(), springRange.endMillisExclusive - springRange.startMillis)

        val autumnDate = LocalDate.of(2026, 11, 1)
        val autumn = schedule(autumnDate.minusDays(1), LocalTime.of(1, 30), newYork)
        val first = Instant.parse("2026-11-01T05:30:00Z")
        val second = first.plusSeconds(3600)
        val range = autumn.dayAt(first, newYork).range
        assertEquals(autumnDate.minusDays(1), autumn.dayAt(first.minusMillis(1), newYork).range.date)
        assertEquals(autumnDate, range.date)
        assertEquals(range, autumn.dayAt(second, newYork).range)
        assertEquals(Duration.ofHours(25).toMillis(), range.endMillisExclusive - range.startMillis)
    }

    @Test
    fun zoneChangeKeepsPriorBoundsAndClockRollbackReadsThePreviousPeriod() {
        val now = Instant.parse("2026-12-10T14:00:00Z")
        val newZone = ZoneId.of("Europe/Moscow")
        val old = schedule(date.minusDays(1), morning, zone)
        val changed = old.reconcile(now, newZone)
        val transition = Instant.parse("2026-12-11T01:00:00Z")
        assertEquals(date, changed.dayAt(now, newZone).range.date)
        assertEquals(old.dayFor(date.minusDays(1), zone), changed.dayFor(date.minusDays(1), newZone))
        assertEquals(transition, changed.pending?.start)
        val activated = changed.reconcile(transition, newZone)
        assertEquals(date.plusDays(1), activated.dayAt(transition, newZone).range.date)
        assertEquals(date, activated.dayAt(transition.minusMillis(1), newZone).range.date)
        assertEquals(activated, activated.reconcile(now, newZone))
    }

    @Test
    fun clockRollbackInsideTheSameRuleCannotShortenAnAlreadyObservedPeriod() {
        val original = schedule(date.minusDays(1), morning, zone)
        val later = Instant.parse("2026-12-16T14:00:00Z")
        val observed = original.reconcile(later, zone)
        val rolledBack = Instant.parse("2026-12-13T12:00:00Z")
        assertEquals(LocalDate.of(2026, 12, 13), observed.dayAt(rolledBack, zone).range.date)
        assertEquals(observed, observed.reconcile(rolledBack, ZoneId.of("Europe/Moscow")))
        assertThrows(IllegalArgumentException::class.java) {
            observed.changeTime(rolledBack, LocalTime.NOON, zone)
        }
    }

    @Test
    fun returningToOriginalZoneDoesNotReintroduceAPastBoundary() {
        val away = ZoneId.of("America/New_York")
        val first = schedule(date.minusDays(1), morning, zone)
        val traveled = first.reconcile(Instant.parse("2026-12-10T14:00:00Z"), away)
        val returnTime = Instant.parse("2026-12-11T06:00:00Z")
        assertEquals(date, traveled.dayAt(returnTime, away).range.date)

        val returned = traveled.reconcile(returnTime, zone)
        assertEquals(date, returned.dayAt(returnTime, zone).range.date)
        val next = Instant.parse("2026-12-12T04:00:00Z")
        assertEquals(next, returned.pending?.start)
        assertEquals(date.plusDays(1), returned.dayAt(next, zone).range.date)
    }

    @Test
    fun historicalNightTimeUsesFollowingCalendarDateAndEditingStaysInRange() {
        val days = schedule(date.minusDays(1), morning, zone)
        val range = days.dayFor(date, zone).range
        val now = Instant.parse("2026-12-12T12:00:00Z")
        val original = Instant.parse("2026-12-11T02:00:00Z").toEpochMilli()
        assertEquals(EntryTime.Valid(original), resolveEntryTime(date, "02:00", zone, now, range = range))
        val edited = Instant.parse("2026-12-11T03:59:00Z").toEpochMilli()
        assertEquals(EntryTime.Valid(edited), resolveEntryTime(date, "03:59", zone, now, original, range))
        assertTrue(range.contains(edited))
        assertEquals(
            EntryTime.Valid(range.startMillis),
            resolveEntryTime(date, "04:00", zone, now, original, range),
        )
        assertEquals(EntryTime.Future, resolveEntryTime(date, "02:01", zone, Instant.ofEpochMilli(original), range = range))
    }

    @Test
    fun legacyHistoryJoinsFirstTokyoRuleEvenWhenDeviceIsInLosAngeles() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val losAngeles = ZoneId.of("America/Los_Angeles")
        val now = Instant.parse("2026-12-10T00:00:00Z")
        val days = AccountingDays().changeTime(now, LocalTime.NOON, tokyo).reconcile(now, losAngeles)
        val yesterday = days.dayFor(date.minusDays(1), losAngeles)
        val today = days.dayAt(now, losAngeles)

        assertEquals(tokyo, yesterday.zone)
        assertEquals(today.range.startMillis, yesterday.range.endMillisExclusive)
        assertFalse(yesterday.range.contains(now.toEpochMilli()))
        assertEquals(
            EntryTime.Valid(EntryPlacement(now.toEpochMilli(), date, tokyo)),
            days.resolveHistoryTime(date, "09:00", now, losAngeles),
        )
        assertEquals(yesterday, days.dayAt(Instant.ofEpochMilli(today.range.startMillis - 1), losAngeles))
        assertEquals(today, days.dayAt(Instant.ofEpochMilli(today.range.startMillis), losAngeles))
    }

    @Test
    fun midnightScheduleKeepsPastPeriodsAcrossEastWestAndReturnTrips() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val losAngeles = ZoneId.of("America/Los_Angeles")
        val start = Instant.parse("2026-12-10T12:00:00Z")
        var days = AccountingDays().reconcile(start, zone)
        val previous = days.dayFor(date.minusDays(1), zone)
        val completed = mutableListOf(previous)
        var now = start
        for (destination in listOf(tokyo, losAngeles, zone)) {
            val before = days.dayAt(now, destination)
            days = days.reconcile(now, destination)
            val transition = days.pending!!.start
            val during = days.dayAt(now, destination)
            assertEquals(before.range.date, during.range.date)
            assertEquals(before.zone, during.zone)
            val displayedTime = entryTimeFormat.format(now.atZone(during.zone))
            assertEquals(
                EntryTime.Valid(EntryPlacement(now.toEpochMilli(), during.range.date, during.zone)),
                days.resolveHistoryTime(during.range.date, displayedTime, now, destination),
            )
            completed += days.dayAt(transition.minusMillis(1), destination)
            days = days.reconcile(transition, destination)
            val next = days.dayAt(transition, destination)
            assertEquals(during.range.date.plusDays(1), next.range.date)
            assertEquals(destination, next.zone)
            assertEquals(next, days.dayAt(transition.plusMillis(1), destination))
            for (past in completed) {
                assertEquals(past, days.dayFor(past.range.date, destination))
            }
            now = transition.plusSeconds(12 * 3600)
        }
        completed.zipWithNext().forEach { (left, right) ->
            assertEquals(left.range.endMillisExclusive, right.range.startMillis)
        }
    }

    @Test
    fun changingStartTimeDuringTravelKeepsCompletedPeriodsAndFillsMissedDays() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val start = Instant.parse("2026-12-29T12:00:00Z")
        val initial = AccountingDays().reconcile(start, zone)
        val traveled = initial.reconcile(start.plusSeconds(60), tokyo)
        val changed = traveled.changeTime(start.plusSeconds(120), LocalTime.of(23, 59), tokyo)
        val cutover = changed.pending!!.start
        val later = cutover.plusSeconds(4 * 86_400)
        val restored = changed.reconcile(later, tokyo)
        val firstDate = LocalDate.of(2026, 12, 29)
        assertEquals(initial.dayFor(firstDate.minusDays(1), zone), restored.dayFor(firstDate.minusDays(1), tokyo))
        assertEquals(LocalDate.of(2027, 1, 3), restored.dayAt(later, tokyo).range.date)
        for (offset in 0L..4L) {
            val day = restored.dayFor(firstDate.plusDays(offset), tokyo).range
            val next = restored.dayFor(day.date.plusDays(1), tokyo).range
            assertEquals(day.endMillisExclusive, next.startMillis)
            assertEquals(next, restored.dayAt(Instant.ofEpochMilli(next.startMillis), tokyo).range)
        }
    }

    @Test
    fun historyUsesTheSamePeriodForDstOverlapAndRejectsNonexistentTime() {
        val newYork = ZoneId.of("America/New_York")
        val spring = LocalDate.of(2026, 3, 8)
        val fall = LocalDate.of(2026, 11, 1)
        val days = schedule(spring.minusDays(1), LocalTime.MIDNIGHT, newYork)
        val later = Instant.parse("2026-11-05T00:00:00Z")
        assertEquals(EntryTime.Invalid, days.resolveHistoryTime(spring, "02:30", later, zone))
        val first = Instant.parse("2026-11-01T05:30:00Z")
        val second = first.plusSeconds(3600)
        for (now in listOf(first, second)) {
            assertEquals(
                EntryTime.Valid(EntryPlacement(now.toEpochMilli(), fall, newYork)),
                days.resolveHistoryTime(fall, "01:30", now, zone),
            )
            assertEquals(fall, days.dayAt(now, zone).range.date)
        }
    }

    @Test
    fun preservingLegacyMetadataAndMovingToAnExplicitNewDateUseDifferentSaveInputs() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val now = Instant.parse("2026-12-12T12:00:00Z")
        val days = schedule(date.minusDays(1), morning, zone)
        val old = EntryPlacement(Instant.parse("2026-12-10T00:15:12Z").toEpochMilli(), date, tokyo)
        assertEquals(EntryTime.Valid(old), days.resolveHistoryTime(date, "09:15", now, tokyo, old))
        val moved = EntryPlacement(Instant.parse("2026-12-12T02:00:00Z").toEpochMilli(), date.plusDays(1), zone)
        assertEquals(EntryTime.Valid(moved), days.resolveHistoryTime(moved.date, "02:00", now, tokyo, old))
    }

    private fun schedule(date: LocalDate, time: LocalTime, zone: ZoneId) =
        AccountingDays(listOf(AccountingDayRule(date, date, time, zone)))
}
