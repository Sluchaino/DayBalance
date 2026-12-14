package com.example.daybalance.ui.weight

import androidx.lifecycle.ViewModelStore
import com.example.daybalance.R
import com.example.daybalance.data.local.dao.WeightEntryDao
import com.example.daybalance.data.local.entity.WeightEntryEntity
import com.example.daybalance.data.repository.WeightRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WeightViewModelTest {
    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun midnightUpdatesTodayAndKeepsYesterdayMeasurement() = runTest {
        val origin = Instant.parse("2026-12-09T20:59:59Z")
        val clock = TestClock(ZoneId.of("Europe/Moscow")) { origin.plusMillis(testScheduler.currentTime) }
        val dao = TestDao()
        val date = LocalDate.now(clock)
        dao.rows.value = listOf(WeightEntryEntity(1, 75_000, date.toEpochDay(), origin.toEpochMilli()))
        val store = ViewModelStore()
        try {
            val model = WeightViewModel(WeightRepository(dao), clock, MutableStateFlow(Unit))
            store.put("weight", model)
            val history = model.history
            backgroundScope.launch { model.summary.collect {} }
            runCurrent()
            assertEquals(date, history.value.date)
            val oldSummary = (model.summary.value as WeightLoad.Ready).value
            assertEquals(75_000, oldSummary.todayEntry?.weightGrams)

            advanceTimeBy(1_000)
            runCurrent()
            val newSummary = (model.summary.value as WeightLoad.Ready).value
            assertEquals(date.plusDays(1), history.value.date)
            assertEquals(date.plusDays(1), newSummary.today)
            assertEquals(oldSummary.latest, newSummary.latest)
            assertNull(newSummary.todayEntry)
            model.openToday()
            val newForm = model.action.value?.mutation as WeightMutation.Save
            assertEquals(date.plusDays(1), newForm.date)
            assertEquals("", newForm.input)
        } finally {
            store.clear()
        }
    }

    @Test
    fun zoneChangeRejectsSavingAnOpenFormForANowFutureDate() = runTest {
        val now = Instant.parse("2026-12-09T22:00:00Z")
        val clock = TestClock(ZoneId.of("Europe/Moscow")) { now }
        val dao = TestDao()
        val changes = MutableStateFlow(0)
        val store = ViewModelStore()
        try {
            val model = WeightViewModel(WeightRepository(dao), clock, changes.map { Unit })
            store.put("weight", model)
            val date = LocalDate.now(clock)
            val history = model.history
            runCurrent()
            model.selectDate(date.plusDays(1))
            assertEquals(date, history.value.date)
            model.openSelectedDay()
            model.changeInput("78,5")

            clock.currentZone = ZoneId.of("America/New_York")
            changes.value++
            runCurrent()
            assertEquals(date.minusDays(1), history.value.date)
            model.confirm()
            runCurrent()
            assertEquals(R.string.weight_future_error, model.action.value?.error)
            assertTrue(dao.rows.value.isEmpty())
        } finally {
            store.clear()
        }
    }

    @Test
    fun initialMeasurementRequiresTheCurrentCalendarDateAndCompletesOnce() = runTest {
        val origin = Instant.parse("2026-12-09T20:59:59Z")
        val clock = TestClock(ZoneId.of("Europe/Moscow")) { origin.plusMillis(testScheduler.currentTime) }
        val dao = TestDao()
        val store = ViewModelStore()
        try {
            val model = WeightViewModel(WeightRepository(dao), clock, MutableStateFlow(Unit))
            store.put("weight", model)
            var completions = 0
            model.openInitialMeasurement()
            model.changeInput("78,5")

            advanceTimeBy(1_000)
            model.confirm { completions++ }
            runCurrent()
            assertEquals(R.string.weight_initial_date_changed, model.action.value?.error)
            assertEquals(0, completions)
            assertEquals(0, dao.inserts)

            model.dismiss()
            model.openInitialMeasurement()
            model.changeInput("78,5")
            repeat(2) { model.confirm { completions++ } }
            runCurrent()
            assertEquals(1, dao.inserts)
            assertEquals(0, completions)

            dao.allowInsert.complete(Unit)
            runCurrent()
            val saved = dao.rows.value.single()
            assertEquals(LocalDate.now(clock).toEpochDay(), saved.measurementDate)
            assertEquals(clock.millis(), saved.occurredAt)
            assertEquals(1, completions)
        } finally {
            store.clear()
        }
    }

    @Test
    fun rapidConfirmAndDismissWhileSavingSubmitOnlyOnce() = runTest {
        val now = Instant.parse("2026-12-09T12:00:00Z")
        val clock = TestClock(ZoneId.of("UTC")) { now }
        val dao = TestDao()
        val store = ViewModelStore()
        try {
            val model = WeightViewModel(WeightRepository(dao), clock, MutableStateFlow(Unit))
            store.put("weight", model)
            model.history
            runCurrent()
            model.openSelectedDay()
            model.changeInput("78,5")
            model.confirm()
            repeat(10) { model.confirm() }
            runCurrent()
            assertEquals(true, model.action.value?.busy)
            model.dismiss()
            assertNotNull(model.action.value)
            assertEquals(1, dao.inserts)
            dao.allowInsert.complete(Unit)
            runCurrent()
            assertNull(model.action.value)
            assertEquals(78_500, dao.rows.value.single().weightGrams)
        } finally {
            store.clear()
        }
    }

    private class TestClock(var currentZone: ZoneId, private val now: () -> Instant) : Clock() {
        override fun getZone() = currentZone
        override fun withZone(zone: ZoneId) = TestClock(zone, now)
        override fun instant() = now()
    }

    private class TestDao : WeightEntryDao() {
        val rows = MutableStateFlow(emptyList<WeightEntryEntity>())
        val allowInsert = CompletableDeferred<Unit>()
        var inserts = 0
            private set

        override fun observeDay(epochDay: Long) = rows.map { entries ->
            entries.firstOrNull { it.measurementDate == epochDay }
        }

        override fun observeHistory() = rows.map { entries -> entries.sortedBy { it.measurementDate } }

        override fun observeSummary(today: Long) = rows.map { entries ->
            val sorted = entries.sortedByDescending { it.measurementDate }
            sorted.take(2) + sorted.drop(2).filter { it.measurementDate == today }
        }

        override suspend fun insert(entry: WeightEntryEntity): Long {
            inserts++
            allowInsert.await()
            rows.value = rows.value + entry.copy(id = inserts.toLong())
            return inserts.toLong()
        }

        override suspend fun updateDay(epochDay: Long, grams: Int): Int = error("Unexpected update")
        override suspend fun updateWeight(id: Long, grams: Int): Int = error("Unexpected edit")
        override suspend fun findDay(epochDay: Long): WeightEntryEntity? = error("Unexpected history edit")
        override suspend fun updateMeasurementDate(id: Long, targetDay: Long): Int = error("Unexpected move")
        override suspend fun delete(id: Long): Int = error("Unexpected delete")
    }
}
