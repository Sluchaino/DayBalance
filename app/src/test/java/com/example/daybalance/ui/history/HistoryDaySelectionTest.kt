package com.example.daybalance.ui.history

import com.example.daybalance.domain.time.AccountingDay
import com.example.daybalance.domain.time.dayRangeFor
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryDaySelectionTest {
    @Test
    fun firstRecordQueryWaitsForTheActualAccountingDate() = runTest {
        val clock = Clock.fixed(Instant.parse("2026-12-10T02:00:00Z"), ZoneOffset.UTC)
        val periods = MutableStateFlow<AccountingDay?>(null)
        val requested = mutableListOf<LocalDate>()
        val selection = HistoryDaySelection(
            backgroundScope, clock, flowOf(Unit), "loading", "error",
            accountingDays = periods.filterNotNull(),
        ) { date ->
            requested += date
            flowOf("records")
        }
        runCurrent()
        assertFalse(selection.state.value.hasDay)
        assertTrue(requested.isEmpty())

        val previousDay = LocalDate.now(clock).minusDays(1)
        periods.value = AccountingDay(dayRangeFor(previousDay, clock.zone), clock.zone)
        runCurrent()
        assertEquals(listOf(previousDay), requested)
        assertEquals("records", selection.state.value.history)
    }

    @Test
    fun calendarSubscribersDoNotLoadIndividualRecords() = runTest {
        val records = MutableStateFlow("initial records")
        val clock = Clock.fixed(Instant.parse("2026-12-10T12:00:00Z"), ZoneOffset.UTC)
        val selection = HistoryDaySelection(
            backgroundScope, clock, flowOf(Unit), "loading", "error", loadWhileSubscribed = true,
        ) { records }
        backgroundScope.launch { selection.today.collect {} }
        runCurrent()
        assertEquals(0, records.subscriptionCount.value)

        val list = backgroundScope.launch { selection.state.collect {} }
        runCurrent()
        assertEquals(1, records.subscriptionCount.value)
        assertEquals("initial records", selection.state.value.history)

        list.cancel()
        runCurrent()
        assertEquals(0, records.subscriptionCount.value)
        records.value = "updated records"
        selection.previousDay()

        backgroundScope.launch { selection.state.collect {} }
        runCurrent()
        assertEquals(selection.today.value?.minusDays(1), selection.state.value.date)
        assertEquals("updated records", selection.state.value.history)
    }
}
