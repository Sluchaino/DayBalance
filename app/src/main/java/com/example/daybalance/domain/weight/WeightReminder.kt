package com.example.daybalance.domain.weight

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

internal data class WeightReminderSettings(
    val enabled: Boolean = false,
    val day: DayOfWeek = DayOfWeek.MONDAY,
    val time: LocalTime = LocalTime.of(9, 0),
)

internal fun WeightReminderSettings.nextOccurrence(
    now: ZonedDateTime,
    handledDate: LocalDate?,
): ZonedDateTime {
    val date = now.toLocalDate().with(TemporalAdjusters.nextOrSame(day))
    val upcoming = if (date.atTime(time).atZone(now.zone).isBefore(now)) date.plusWeeks(1) else date
    val next = if (handledDate != null && upcoming.weekStart() == handledDate.weekStart()) {
        upcoming.plusWeeks(1)
    } else upcoming
    // Resolve the configured wall time anew after a daylight-saving transition.
    return next.atTime(time).atZone(now.zone)
}

private fun LocalDate.weekStart(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
