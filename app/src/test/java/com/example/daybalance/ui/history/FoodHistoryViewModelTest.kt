package com.example.daybalance.ui.history

import androidx.lifecycle.ViewModelStore
import com.example.daybalance.R
import com.example.daybalance.data.local.dao.FoodEventDao
import com.example.daybalance.data.local.dao.FoodHistoryRow
import com.example.daybalance.data.local.entity.FoodEventEntity
import com.example.daybalance.data.repository.FoodRepository
import com.example.daybalance.domain.model.FoodEventType
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FoodHistoryViewModelTest {
    private val day = LocalDate.of(2026, 1, 1)
    private val zone = ZoneId.of("Europe/Moscow")
    private val now = day.atTime(14, 25, 33).atZone(zone).toInstant()
    private val clock = TestClock(now, zone)
    private val changes = MutableStateFlow(0)
    private val dao = TestDao()
    private val store = ViewModelStore()
    private lateinit var model: FoodHistoryViewModel

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun todayShowsChronologicalEventsIncludingMidnightAndStableTies() = checkHistory {
        val prior = seed(day.minusDays(1), 23, 59)
        val last = seed(day, 10)
        val first = seed(day, 0)
        val tied = seed(day, 0)
        runCurrent()

        assertEquals(day, model.uiState.value.date)
        assertEquals(listOf(first, tied, last), ids)
        assertTrue(events.all { it.eventType == FoodEventType.MAIN })
        model.previousDay()
        runCurrent()
        assertEquals(LocalDate.of(2025, 12, 31), model.uiState.value.date)
        assertEquals(listOf(prior), ids)
        model.nextDay()
        runCurrent()
        assertEquals(listOf(first, tied, last), ids)
    }

    @Test
    fun rapidDateChangesCannotLeaveRowsFromTheAbandonedQuery() = checkHistory {
        val yesterday = day.minusDays(1)
        val first = seed(yesterday, 12)
        seed(day, 10)
        dao.slowDay = yesterday.toEpochDay()
        model.previousDay()
        runCurrent()
        assertEquals(FoodHistory.Loading, model.uiState.value.history)
        model.nextDay()
        model.previousDay()
        model.selectDate(day.minusDays(2))
        runCurrent()
        assertTrue(events.isEmpty())
        advanceTimeBy(500)
        runCurrent()
        assertTrue(events.isEmpty())
        model.nextDay()
        advanceTimeBy(501)
        runCurrent()
        assertEquals(listOf(first), ids)
    }

    @Test
    fun todayUsesCurrentMinuteAndConsecutiveFormsCanSaveBothTypes() = checkHistory {
        repeat(2) {
            model.addEvent()
            assertEquals("14:25", form.time)
            assertEquals(FoodEventType.MAIN, form.type)
            model.confirmAction()
            runCurrent()
        }
        model.addEvent()
        model.changeType(FoodEventType.SNACK)
        model.confirmAction()
        runCurrent()

        assertEquals(listOf(FoodEventType.MAIN, FoodEventType.MAIN, FoodEventType.SNACK), events.map { it.eventType })
        assertEquals(3, ids.distinct().size)
        assertTrue(events.all { it.occurredAt == millis(day, 14, 25) && it.createdAt == now.toEpochMilli() })
    }

    @Test
    fun pastDayDefaultsToNoonAndSaveUsesSelectedDate() = checkHistory {
        val yesterday = day.minusDays(1)
        model.previousDay()
        runCurrent()
        model.addEvent()
        assertEquals("12:00", form.time)
        assertEquals(yesterday, form.date)
        model.confirmAction()
        runCurrent()
        val event = events.single()
        assertEquals(millis(yesterday, 12), event.occurredAt)
        assertEquals(now.toEpochMilli(), event.createdAt)
        assertEquals(zone.id, event.zoneId)
        model.nextDay()
        runCurrent()
        assertTrue(events.isEmpty())
    }

    @Test
    fun rejectsFutureDateFutureMinuteAndInvalidTime() = checkHistory {
        model.nextDay()
        model.selectDate(day.plusDays(10))
        assertEquals(day, model.uiState.value.date)
        model.addEvent()
        model.changeTime("24:00")
        model.confirmAction()
        runCurrent()
        assertEquals(R.string.history_invalid_time, model.action.value?.error)
        model.changeTime("14:26")
        model.confirmAction()
        runCurrent()
        assertEquals(R.string.food_history_future_time, model.action.value?.error)

        model.changeTime("00:00")
        clock.current = now.minusSeconds(86_400)
        model.confirmAction()
        runCurrent()
        assertEquals(R.string.food_history_future_time, model.action.value?.error)
        assertTrue(dao.rows.value.isEmpty())
    }

    @Test
    fun editsTimeAndBothTypesInPlaceUsingTheOriginalZoneAfterTravel() = checkHistory {
        val yesterday = day.minusDays(1)
        val id = seed(yesterday, 0, 5)
        val untouched = seed(yesterday, 12)
        val original = dao.rows.value.first()
        val other = dao.rows.value.last()
        clock.currentZone = ZoneId.of("America/New_York")
        model.previousDay()
        runCurrent()
        assertEquals(listOf(id, untouched), ids)

        model.editEvent(events.first())
        assertEquals("00:05", form.time)
        model.changeType(FoodEventType.SNACK)
        model.changeTime("11:30")
        model.confirmAction()
        runCurrent()
        assertEquals(FoodEventType.SNACK, events.first().eventType)
        assertEquals(millis(yesterday, 11, 30), events.first().occurredAt)

        model.editEvent(events.first())
        model.changeType(FoodEventType.MAIN)
        model.confirmAction()
        runCurrent()
        assertEquals(other, dao.rows.value.last())
        assertEquals(original.copy(occurredAt = millis(yesterday, 11, 30)), dao.rows.value.first())
    }

    @Test
    fun followsNewLocalTodayAfterZoneChangeWithoutMovingEvents() = checkHistory {
        val id = seed(day, 0, 15)
        clock.current = Instant.parse("2025-12-31T22:00:00Z")
        clock.currentZone = ZoneId.of("America/New_York")
        changes.value++
        runCurrent()
        assertEquals(day.minusDays(1), model.uiState.value.today)
        assertEquals(day.minusDays(1), model.uiState.value.date)
        assertTrue(events.isEmpty())

        clock.currentZone = zone
        changes.value++
        runCurrent()
        assertEquals(day, model.uiState.value.today)
        assertEquals(day, model.uiState.value.date)
        assertEquals(listOf(id), ids)
        assertEquals(zone.id, events.single().zoneId)
    }

    @Test
    fun cancelsDeletionThenDeletesOnlySelectedRowAndHandlesRepeat() = checkHistory {
        val selected = seed(day, 0)
        val other = seed(day.minusDays(1), 12)
        runCurrent()
        val event = events.single()
        model.deleteEvent(event)
        model.dismissAction()
        model.confirmAction()
        runCurrent()
        assertEquals(listOf(selected), ids)

        model.deleteEvent(event)
        model.confirmAction()
        runCurrent()
        assertNull(model.action.value)
        assertTrue(events.isEmpty())
        assertEquals(listOf(other), dao.rows.value.map { it.id })

        model.deleteEvent(event)
        model.confirmAction()
        runCurrent()
        assertEquals(R.string.food_history_missing, model.action.value?.error)
        assertEquals(listOf(other), dao.rows.value.map { it.id })
    }

    @Test
    fun duplicateConfirmationWhileSavingDoesNotInsertTwice() = checkHistory {
        val gate = CompletableDeferred<Unit>()
        dao.insertGate = gate
        model.addEvent()
        model.confirmAction()
        runCurrent()
        model.confirmAction()
        model.dismissAction()
        assertEquals(true, model.action.value?.busy)
        gate.complete(Unit)
        runCurrent()
        assertEquals(1, events.size)
        assertNull(model.action.value)
    }

    @Test
    fun failedSaveKeepsFormAndCanBeRetried() = checkHistory {
        dao.failInsert = true
        model.addEvent()
        model.changeTime("08:35")
        model.changeType(FoodEventType.SNACK)
        model.confirmAction()
        runCurrent()
        assertTrue(events.isEmpty())
        assertEquals(R.string.food_history_save_error, model.action.value?.error)
        assertEquals("08:35", form.time)
        assertEquals(FoodEventType.SNACK, form.type)

        dao.failInsert = false
        model.confirmAction()
        runCurrent()
        assertEquals(millis(day, 8, 35), events.single().occurredAt)
        assertNull(model.action.value)
    }

    @Test
    fun loadFailureCanBeRetried() = checkHistory {
        val yesterday = day.minusDays(1)
        val id = seed(yesterday, 12)
        seed(yesterday.minusDays(1), 12)
        dao.failReadDay = yesterday.toEpochDay()
        model.previousDay()
        runCurrent()
        assertEquals(FoodHistory.Error, model.uiState.value.history)

        dao.failReadDay = null
        model.retry()
        runCurrent()
        assertEquals(listOf(id), ids)
        assertEquals(24L, entries.single().intervalSincePreviousMain?.toHours())
    }

    private fun checkHistory(block: suspend TestScope.() -> Unit) = runTest {
        model = FoodHistoryViewModel(
            FoodRepository(dao), clock, changes.map { Unit },
            historyDispatcher = StandardTestDispatcher(testScheduler),
        )
        store.put("foodHistory", model)
        backgroundScope.launch { model.uiState.collect {} }
        try {
            runCurrent()
            block()
        } finally {
            store.clear()
        }
    }

    private val entries get() = (model.uiState.value.history as FoodHistory.Loaded).entries
    private val events get() = entries.map { it.event }
    private val ids get() = events.map { it.id }
    private val form get() = model.action.value?.mutation as FoodHistoryMutation.Save

    private fun millis(date: LocalDate, hour: Int, minute: Int = 0): Long =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private suspend fun seed(date: LocalDate, hour: Int, minute: Int = 0): Long =
        FoodRepository(dao).addEvent(FoodEventType.MAIN, millis(date, hour, minute), now.toEpochMilli(), zone)

    private class TestClock(var current: Instant, var currentZone: ZoneId) : Clock() {
        override fun getZone() = currentZone
        override fun instant() = current
        override fun withZone(zone: ZoneId): Clock = fixed(current, zone)
    }

    private class TestDao : FoodEventDao {
        override fun observeDailyCounts(firstDay: Long, lastDay: Long) = error("Unused statistics query")

        val rows = MutableStateFlow<List<FoodEventEntity>>(emptyList())
        var slowDay: Long? = null
        var failReadDay: Long? = null
        var failInsert = false
        var insertGate: CompletableDeferred<Unit>? = null
        private var nextId = 1L

        override fun observeEventsForDay(epochDay: Long): Flow<List<FoodEventEntity>> = error("Unused today query")

        override fun observeHistoryForDay(epochDay: Long): Flow<List<FoodHistoryRow>> = flow {
            check(epochDay != failReadDay)
            if (epochDay == slowDay) delay(500)
            emitAll(rows.map { events ->
                var previousMainAt: Long? = null
                events.sortedWith(compareBy<FoodEventEntity> { it.occurredAt }.thenBy { it.id }).mapNotNull { event ->
                    val predecessor = previousMainAt.takeIf { event.eventType == FoodEventType.MAIN }
                    if (event.eventType == FoodEventType.MAIN) previousMainAt = event.occurredAt
                    FoodHistoryRow(event, predecessor).takeIf { event.accountingEpochDay == epochDay }
                }
            })
        }

        override suspend fun insert(event: FoodEventEntity): Long {
            check(!failInsert)
            insertGate?.await()
            val id = nextId++
            rows.value += event.copy(id = id)
            return id
        }

        override suspend fun updateEvent(
            id: Long, type: FoodEventType, occurredAt: Long, epochDay: Long?, zoneId: String?,
        ): Int {
            if (rows.value.none { it.id == id }) return 0
            rows.value = rows.value.map {
                if (it.id != id) it else it.copy(
                    eventType = type, occurredAt = occurredAt,
                    accountingEpochDay = epochDay ?: it.accountingEpochDay, zoneId = zoneId ?: it.zoneId,
                )
            }
            return 1
        }

        override suspend fun deleteEvent(id: Long): Int {
            val sizeBefore = rows.value.size
            rows.value = rows.value.filterNot { it.id == id }
            return sizeBefore - rows.value.size
        }

        override fun observeEventsBetween(startInclusive: Long, endExclusive: Long): Flow<List<FoodEventEntity>> =
            error("Expected a saved-date query")

        override suspend fun getEventsBetween(startInclusive: Long, endExclusive: Long): List<FoodEventEntity> =
            error("Expected a saved-date query")
    }
}
