package com.example.daybalance.domain.time

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

internal val entryTimeFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)

internal sealed interface EntryTime<out T> {
    data class Valid<T>(val value: T) : EntryTime<T>
    data object Invalid : EntryTime<Nothing>
    data object Future : EntryTime<Nothing>
}

internal data class EntryPlacement(val millis: Long, val date: LocalDate, val zone: ZoneId)

internal fun resolveEntryTime(
    date: LocalDate,
    input: String,
    zone: ZoneId,
    now: Instant,
    originalMillis: Long? = null,
    range: DayRange = dayRangeFor(date, zone),
): EntryTime<Long> {
    val time = try {
        LocalTime.parse(input.trim(), entryTimeFormat)
    } catch (_: DateTimeException) {
        return EntryTime.Invalid
    }
    val original = originalMillis?.let { Instant.ofEpochMilli(it).atZone(zone) }
    if (original != null && time == original.toLocalTime().withSecond(0).withNano(0)) {
        return EntryTime.Valid(originalMillis)
    }

    val firstDate = Instant.ofEpochMilli(range.startMillis).atZone(zone).toLocalDate()
    val lastDate = Instant.ofEpochMilli(range.endMillisExclusive - 1).atZone(zone).toLocalDate()
    val current = now.atZone(zone)
    val candidates = generateSequence(firstDate) { it.plusDays(1).takeIf { next -> next <= lastDate } }
        .mapNotNull { candidateDate ->
            val local = candidateDate.atTime(time)
            val preferredOffset = original?.offset ?: current.takeIf { it.toLocalDate() == candidateDate }?.offset
            zone.rules.getValidOffsets(local)
                .sortedBy { it != preferredOffset }
                .map(local::toInstant)
                .firstOrNull { range.contains(it.toEpochMilli()) }
        }.toList()
    val instant = candidates.firstOrNull {
        original != null && it.atZone(zone).toLocalDate() == original.toLocalDate()
    } ?: candidates.firstOrNull { it <= now } ?: candidates.firstOrNull()
    return when {
        instant == null -> EntryTime.Invalid
        instant > now -> EntryTime.Future
        else -> EntryTime.Valid(instant.toEpochMilli())
    }
}

internal fun AccountingDays.resolveHistoryTime(
    date: LocalDate,
    input: String,
    now: Instant,
    deviceZone: ZoneId,
    original: EntryPlacement? = null,
): EntryTime<EntryPlacement> {
    val day = dayFor(date, deviceZone)
    val time = input.trim()
    if (original != null && original.date == date &&
        time == entryTimeFormat.format(Instant.ofEpochMilli(original.millis).atZone(original.zone))
    ) {
        // A change to the amount or type alone leaves the saved time and grouping intact.
        return EntryTime.Valid(original)
    }
    if (date > dayAt(now, deviceZone).range.date) return EntryTime.Future
    val previousTime = original?.takeIf { it.date == date && day.range.contains(it.millis) }?.millis
    return when (val resolved = resolveEntryTime(date, time, day.zone, now, previousTime, day.range)) {
        EntryTime.Invalid -> EntryTime.Invalid
        EntryTime.Future -> EntryTime.Future
        is EntryTime.Valid -> {
            val millis = resolved.value
            val period = dayAt(Instant.ofEpochMilli(millis), deviceZone)
            EntryTime.Valid(EntryPlacement(millis, period.range.date, period.zone))
        }
    }
}
