package com.example.daybalance.domain.time

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal data class AccountingDay(val range: DayRange, val zone: ZoneId)

/**
 * A recurring schedule starting at a specific instant. The first accounting date is
 * sequential even when the new local boundary falls on the same calendar date.
 */
internal data class AccountingDayRule(
    val firstDate: LocalDate,
    val boundaryDate: LocalDate,
    val time: LocalTime,
    val zone: ZoneId,
    val start: Instant = accountingBoundary(boundaryDate, time, zone),
) {
    fun dateAt(instant: Instant): LocalDate {
        val localDate = instant.atZone(zone).toLocalDate()
        val date = if (instant < accountingBoundary(localDate, time, zone)) localDate.minusDays(1) else localDate
        return firstDate.plusDays(ChronoUnit.DAYS.between(boundaryDate, date).coerceAtLeast(0))
    }

    fun boundaryFor(date: LocalDate): Instant =
        if (date == firstDate) start else accountingBoundary(
            boundaryDate.plusDays(ChronoUnit.DAYS.between(firstDate, date)), time, zone,
        )
}

internal data class AccountingDays(
    val rules: List<AccountingDayRule> = emptyList(),
    val pending: AccountingDayRule? = null,
    val pendingZoneChange: Boolean = false,
    val latestOpenedStart: Instant? = null,
) {
    val dayStartTime: LocalTime get() = pending?.time ?: rules.lastOrNull()?.time ?: LocalTime.MIDNIGHT

    fun reconcile(now: Instant, zone: ZoneId): AccountingDays {
        if (rules.isEmpty()) {
            val date = now.atZone(zone).toLocalDate()
            val baseline = AccountingDayRule(date, date, LocalTime.MIDNIGHT, zone)
            return copy(rules = listOf(baseline), latestOpenedStart = baseline.start)
        }
        if (latestOpenedStart?.let { now < it } == true) return this
        val active = if (pending != null && now >= pending.start) {
            copy(rules = rules + pending, pending = null, pendingZoneChange = false)
        } else {
            this
        }
        val last = active.rules.last()
        if (now < last.start) return active
        val openRange = active.dayAt(now, zone).range
        val openedStart = Instant.ofEpochMilli(openRange.startMillis)
        val observed = active.copy(latestOpenedStart = openedStart)
        if (observed.pending != null && !observed.pendingZoneChange) return observed
        if (zone == last.zone) {
            val regular = observed.copy(pending = null, pendingZoneChange = false)
            // A trip can extend the open period past its original end. Returning to
            // the original zone must then schedule a future boundary too.
            if (regular.dayAt(now, zone).range.date == openRange.date) return regular
        }
        if (zone == observed.pending?.zone) return observed
        // Keep the open period and apply the device zone at a future boundary.
        return observed.schedule(now, dayStartTime, zone).copy(pendingZoneChange = true)
    }

    fun changeTime(now: Instant, time: LocalTime, zone: ZoneId): AccountingDays {
        val active = reconcile(now, zone)
        val latestStart = active.latestOpenedStart ?: active.rules.last().start
        require(now >= latestStart) { "Clock precedes the latest opened accounting period" }
        if (time == active.dayStartTime && zone == (active.pending ?: active.rules.last()).zone) return active
        return active.schedule(now, time, zone)
    }

    private fun schedule(now: Instant, time: LocalTime, zone: ZoneId): AccountingDays {
        val today = dayAt(now, zone).range.date
        var boundaryDate = now.atZone(zone).toLocalDate()
        while (accountingBoundary(boundaryDate, time, zone) <= now) {
            boundaryDate = boundaryDate.plusDays(1)
        }
        return copy(
            pending = AccountingDayRule(today.plusDays(1), boundaryDate, time, zone),
            pendingZoneChange = false,
        )
    }

    fun dayAt(instant: Instant, deviceZone: ZoneId): AccountingDay {
        val timeline = rules + listOfNotNull(pending)
        val index = timeline.indexOfLast { it.start <= instant }
        if (index >= 0) {
            val date = timeline[index].dateAt(instant)
            val lastDate = timeline.getOrNull(index + 1)?.firstDate?.minusDays(1)
            return dayFor(lastDate?.let(date::coerceAtMost) ?: date, deviceZone)
        }
        val first = timeline.firstOrNull()
        val zone = first?.zone ?: deviceZone
        val date = instant.atZone(zone).toLocalDate()
        val lastLegacyDate = first?.firstDate?.minusDays(1)
        return dayFor(lastLegacyDate?.let(date::coerceAtMost) ?: date, deviceZone)
    }

    fun dayFor(date: LocalDate, fallbackZone: ZoneId): AccountingDay {
        val timeline = rules + listOfNotNull(pending)
        val index = timeline.indexOfLast { it.firstDate <= date }
        val next = timeline.getOrNull(index + 1)
        if (index < 0) {
            val zone = next?.zone ?: fallbackZone
            val legacy = dayRangeFor(date, zone)
            val range = if (next?.firstDate == date.plusDays(1)) {
                legacy.copy(endMillisExclusive = next.start.toEpochMilli())
            } else {
                legacy
            }
            return AccountingDay(range, zone)
        }
        val rule = timeline[index]
        val end = if (next?.firstDate == date.plusDays(1)) next.start else rule.boundaryFor(date.plusDays(1))
        return AccountingDay(
            DayRange(rule.boundaryFor(date).toEpochMilli(), end.toEpochMilli(), date),
            rule.zone,
        )
    }
}

/** The earlier occurrence wins on overlap. A gap starts at its first valid instant. */
internal fun accountingBoundary(date: LocalDate, time: LocalTime, zone: ZoneId): Instant {
    val local = date.atTime(time)
    val offset = zone.rules.getValidOffsets(local).firstOrNull()
    return if (offset != null) local.toInstant(offset) else zone.rules.getTransition(local)!!.instant
}
