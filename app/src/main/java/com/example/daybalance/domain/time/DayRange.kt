package com.example.daybalance.domain.time

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

data class DayRange(
    val startMillis: Long,
    val endMillisExclusive: Long,
    val date: LocalDate,
) {
    fun contains(epochMillis: Long): Boolean =
        epochMillis >= startMillis && epochMillis < endMillisExclusive
}

fun dayRangeFor(date: LocalDate, zone: ZoneId): DayRange = DayRange(
    startMillis = date.atStartOfDay(zone).toInstant().toEpochMilli(),
    endMillisExclusive = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
    date = date,
)

/** Unlike Clock.systemDefaultZone(), this clock follows device zone changes. */
object DeviceClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()
    override fun instant(): Instant = Instant.now()
    override fun withZone(zone: ZoneId): Clock = Clock.system(zone)
}

fun currentDayRange(clock: Clock = DeviceClock): DayRange {
    val zone = clock.zone
    return dayRangeFor(clock.instant().atZone(zone).toLocalDate(), zone)
}

/**
 * Emits the current local calendar day immediately and then again at every local midnight.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun currentDayRangeFlow(
    clock: Clock = DeviceClock,
    timeChanges: Flow<Unit> = flowOf(Unit),
): Flow<DayRange> = timeChanges.flatMapLatest { dayRangesUntilClockChange(clock) }

private fun dayRangesUntilClockChange(clock: Clock): Flow<DayRange> = flow {
    while (true) {
        val range = currentDayRange(clock)
        emit(range)
        delay((range.endMillisExclusive - clock.millis()).coerceAtLeast(1L))
    }
}
