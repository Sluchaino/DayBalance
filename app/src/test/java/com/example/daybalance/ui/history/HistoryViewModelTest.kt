package com.example.daybalance.ui.history

import androidx.lifecycle.ViewModelStore
import com.example.daybalance.R
import com.example.daybalance.data.local.FakeDailyWaterGoalDao
import com.example.daybalance.data.local.dao.WaterEntryDao
import com.example.daybalance.data.local.entity.DailyWaterGoalEntity
import com.example.daybalance.data.local.entity.WaterEntryEntity
import com.example.daybalance.data.repository.WaterGoalRepository
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.model.WeightEntry
import com.example.daybalance.domain.time.dayRangeFor
import com.example.daybalance.domain.water.WaterPortion
import com.example.daybalance.domain.water.WaterInputError
import com.example.daybalance.domain.water.WaterSettings
import com.example.daybalance.domain.weight.WeightPeriod
import com.example.daybalance.ui.weight.WeightLoad
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {
    private val today = LocalDate.of(2026, 1, 1)
    private val zone = ZoneId.of("Europe/Moscow")
    private val start = dayRangeFor(today, zone).startMillis
    private val clock = Clock.fixed(today.atTime(14, 0).atZone(zone).toInstant(), zone)
    private val entries = TestWaterEntryDao()
    private val goals = FakeDailyWaterGoalDao()
    private val water = WaterRepository(entries)
    private val goalRepository = WaterGoalRepository(goals)
    private val store = ViewModelStore()
    private val settings = MutableStateFlow(WaterSettings(400, 30))

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun weightPeriodSwitchesReuseOneHistorySubscription() = runHistoryTest {
        val measurements = listOf(
            WeightEntry(1, 77_200, today.minusYears(4), Instant.EPOCH),
            WeightEntry(2, 78_200, today.minusDays(20), Instant.EPOCH),
            WeightEntry(3, 79_200, today, Instant.EPOCH),
        )
        var subscriptions = 0
        val model = HistoryViewModel(water, goalRepository, settings, clock,
            weightDispatcher = StandardTestDispatcher(testScheduler), observeWeightEntries = {
            flow {
                subscriptions++
                emit(measurements)
            }
        }).also { store.put("history", it) }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.weightAnalytics.collect() }
        runCurrent()
        for ((period, expectedCount) in listOf(
            WeightPeriod.ALL to 3, WeightPeriod.WEEK to 1, WeightPeriod.MONTH to 2, WeightPeriod.QUARTER to 2,
        )) {
            model.selectWeightPeriod(period)
            runCurrent()
            val analytics = (model.weightAnalytics.value as WeightLoad.Ready).value
            assertEquals(period, analytics.period)
            assertEquals(expectedCount, analytics.measurements.size)
            assertEquals(79_200, analytics.statistics.currentAverageGrams)
            assertEquals(77_200, analytics.initialGrams)
            assertEquals(79_200, analytics.latestGrams)
            assertEquals(2_000, analytics.changeGrams)
            assertEquals(expectedCount, analytics.weeklyChart.points.size)
        }
        assertEquals(1, subscriptions)
    }

    @Test
    fun mondayMidnightUpdatesWeeksWithoutChangingMeasurements() = runHistoryTest {
        val sunday = LocalDate.of(2026, 1, 4)
        val start = sunday.atTime(23, 59, 59).toInstant(ZoneOffset.UTC)
        val timeSource = object : Clock() {
            override fun getZone() = ZoneOffset.UTC
            override fun instant() = start.plusMillis(testScheduler.currentTime)
            override fun withZone(zone: ZoneId) = Clock.fixed(instant(), zone)
        }
        val measurements = listOf(WeightEntry(1, 78_400, sunday, start))
        val model = HistoryViewModel(
            water, goalRepository, settings, timeSource,
            timeChanges = flowOf(Unit),
            weightDispatcher = StandardTestDispatcher(testScheduler),
            observeWeightEntries = { flowOf(measurements) },
        ).also { store.put("history", it) }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.weightAnalytics.collect() }
        runCurrent()
        val sundayState = (model.weightAnalytics.value as WeightLoad.Ready).value
        assertEquals(78_400, sundayState.statistics.currentAverageGrams)
        assertEquals(1, sundayState.weeks.single().count)

        advanceTimeBy(1_000)
        runCurrent()
        val mondayState = (model.weightAnalytics.value as WeightLoad.Ready).value
        assertNull(mondayState.statistics.currentAverageGrams)
        assertEquals(78_400, mondayState.statistics.previousAverageGrams)
        assertEquals(listOf(0, 1), mondayState.weeks.map { it.count })
        assertEquals(sundayState.weeklyChart.points, mondayState.weeklyChart.points)
        assertEquals(measurements, mondayState.measurements)
    }

    @Test
    fun todayIncludesMidnightAndSortsNewestFirstEvenWhenTimestampsMatch() = runHistoryTest {
        water.addMilliliters(70, start - 1, start - 1, zone)
        water.addMilliliters(100, start, start, zone)
        water.addMilliliters(200, start + 1, start + 1, zone)
        water.addMilliliters(300, start + 1, start + 1, zone)
        val tomorrow = dayRangeFor(today.plusDays(1), zone).startMillis
        water.addMilliliters(400, tomorrow, tomorrow, zone)
        val model = model()
        runCurrent()

        assertEquals(today, model.uiState.value.date)
        assertEquals(listOf(300L, 200L, 100L), model.loaded.entries.map { it.totalVolumeMl })
        assertEquals(600L, model.loaded.totalMl)
        assertNull(model.loaded.progress)

        model.previousDay()
        runCurrent()
        assertEquals(LocalDate.of(2025, 12, 31), model.uiState.value.date)
        assertEquals(70L, model.loaded.totalMl)
        model.nextDay()
        model.nextDay()
        model.selectDate(today.plusDays(3))
        runCurrent()
        assertEquals(today, model.uiState.value.date)
        assertEquals(600L, model.loaded.totalMl)
    }

    @Test
    fun previousDayUsesItsOwnGoalAndShowsUncappedProgress() = runHistoryTest {
        val yesterday = today.minusDays(1)
        goals.upsert(DailyWaterGoalEntity(yesterday.toEpochDay(), 500))
        goals.upsert(DailyWaterGoalEntity(today.toEpochDay(), 1_000))
        water.addMilliliters(750, start - 1, start - 1, zone)
        val model = model()
        runCurrent()
        assertEquals(1_000L, model.loaded.progress?.goalMl)
        assertEquals(0L, model.loaded.progress?.percentage)
        assertTrue(model.loaded.entries.isEmpty())

        model.selectDate(yesterday)
        runCurrent()
        assertEquals(500L, model.loaded.progress?.goalMl)
        assertEquals(150L, model.loaded.progress?.percentage)

        model.previousDay()
        runCurrent()
        assertEquals(0L, model.loaded.totalMl)
        assertTrue(model.loaded.entries.isEmpty())
        assertNull(model.loaded.progress)
    }

    @Test
    fun historyKeepsTheSavedDayAcrossZonesAndDaylightSavingTime() = runHistoryTest {
        val date = LocalDate.of(2026, 3, 8)
        val newYork = ZoneId.of("America/New_York")
        val midnightInNewYork = date.atStartOfDay(newYork).toInstant()
        val nextMidnightInNewYork = date.plusDays(1).atStartOfDay(newYork).toInstant()
        val lastMinute = nextMidnightInNewYork.minusSeconds(60).toEpochMilli()
        water.addMilliliters(100, midnightInNewYork.toEpochMilli(), midnightInNewYork.toEpochMilli(), newYork)
        water.addMilliliters(200, lastMinute, lastMinute, newYork)
        val sameInstant = date.atTime(12, 0).atZone(newYork).toInstant()

        val newYorkHistory = model(Clock.fixed(sameInstant, newYork))
        runCurrent()
        assertEquals(date, newYorkHistory.uiState.value.date)
        assertEquals(300L, newYorkHistory.loaded.totalMl)

        val moscowHistory = model(Clock.fixed(sameInstant, zone))
        runCurrent()
        assertEquals(date, moscowHistory.uiState.value.date)
        assertEquals(300L, moscowHistory.loaded.totalMl)
        assertTrue(moscowHistory.loaded.entries.all { it.zoneId == newYork.id })
    }

    @Test
    fun missingGoalSnapshotUsesEffectiveProgressionWithoutWritingHistory() = runHistoryTest {
        val first = today.minusDays(4).toEpochDay()
        goalRepository.setInitialGoal(first, 800, 100, 2, 2_000)
        goals.upsert(DailyWaterGoalEntity(first + 2, 850))
        val expectedRows = goals.storedGoals
        val model = model()
        runCurrent()
        assertEquals(1_000L, model.loaded.progress?.goalMl)

        model.selectDate(today.minusDays(2))
        runCurrent()
        assertEquals(850L, model.loaded.progress?.goalMl)
        assertEquals(expectedRows, goals.storedGoals)
    }

    @Test
    fun originalPortionsAndTotalsRemainVisibleAfterNewEntriesAreAdded() = runHistoryTest {
        water.addWaterPortion(WaterPortion(WaterInputType.GLASS, 1, 350, 350), start, start, zone)
        water.addWaterPortion(WaterPortion(WaterInputType.SIP, 3, 20, 60), start, start, zone)
        val model = model()
        runCurrent()
        assertEquals(410L, model.loaded.totalMl)

        water.addWaterPortion(WaterPortion(WaterInputType.GLASS, 1, 400, 400), start + 1, start + 1, zone)
        water.addWaterPortion(WaterPortion(WaterInputType.SIP, 2, 30, 60), start + 1, start + 1, zone)
        runCurrent()
        assertEquals(870L, model.loaded.totalMl)
        assertEquals(listOf(30, 400, 20, 350), model.loaded.entries.map { it.unitVolumeMl })
        assertEquals(listOf(2L, 1L, 3L, 1L), model.loaded.entries.map { it.quantity })
    }

    @Test
    fun switchesIgnoreDelayedResultsAndResetPreviouslyLoadedRowsImmediately() = runHistoryTest {
        val yesterday = dayRangeFor(today.minusDays(1), zone).startMillis
        water.addMilliliters(350, start, start, zone)
        water.addMilliliters(100, yesterday, yesterday, zone)
        val model = model()
        runCurrent()
        assertEquals(350L, model.loaded.totalMl)
        entries.delayedStart = today.minusDays(1).toEpochDay()

        model.previousDay()
        assertEquals(WaterHistory.Loading, model.uiState.value.history)
        runCurrent()
        model.previousDay()
        model.nextDay()
        model.nextDay()
        assertEquals(WaterHistory.Loading, model.uiState.value.history)
        runCurrent()
        advanceTimeBy(2_000)
        runCurrent()

        assertEquals(today, model.uiState.value.date)
        assertEquals(350L, model.loaded.totalMl)
    }

    @Test
    fun loadFailureIsNotEmptyHistoryAndCanBeRetried() = runHistoryTest {
        entries.failNextRead = true
        val model = model()
        runCurrent()
        assertEquals(WaterHistory.Error, model.uiState.value.history)
        model.retry()
        assertEquals(WaterHistory.Loading, model.uiState.value.history)
        runCurrent()
        assertTrue(model.loaded.entries.isEmpty())
    }

    @Test
    fun totalsForManyEntriesExceedIntRangeWithoutLosingRows() = runHistoryTest {
        repeat(1_000) { water.addMilliliters(3_000_000, start, start, zone) }
        val model = model()
        runCurrent()
        assertEquals(1_000, model.loaded.entries.size)
        assertEquals(3_000_000_000L, model.loaded.totalMl)
    }

    @Test
    fun addsMillilitersForSelectedPastDay() = checkPastAddition(WaterInputType.ML, 1)

    @Test
    fun addsGlassesForSelectedPastDay() = checkPastAddition(WaterInputType.GLASS, 400)

    @Test
    fun addsSipsForSelectedPastDay() = checkPastAddition(WaterInputType.SIP, 30)

    private fun checkPastAddition(type: WaterInputType, unit: Int) = runHistoryTest {
        val model = model()
        collectActions(model)
        val yesterday = today.minusDays(1)
        model.selectDate(yesterday)
        runCurrent()
        model.addWater()
        runCurrent()
        assertEquals("12:00", model.form.time)
        model.changeInputType(type)
        model.changeQuantity("3")
        runCurrent()
        assertEquals(3L * unit, model.action.value?.previewMl)
        model.confirmAction()
        runCurrent()

        val row = model.loaded.entries.single()
        assertNull(model.action.value)
        assertEquals(type, row.inputType)
        assertEquals(3L, row.quantity)
        assertEquals(unit, row.unitVolumeMl)
        assertEquals(3L * unit, model.loaded.totalMl)
        assertEquals(yesterday.toEpochDay(), row.accountingEpochDay)
        assertEquals(yesterday.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(), row.occurredAt)
        assertEquals(clock.millis(), row.createdAt)
        assertEquals(zone.id, row.zoneId)
    }

    @Test
    fun changesMilliliterQuantity() = checkQuantityEdit(WaterInputType.ML, 1)

    @Test
    fun changesGlassQuantityKeepingOriginalUnitVolume() = checkQuantityEdit(WaterInputType.GLASS, 350)

    @Test
    fun changesSipQuantityKeepingOriginalUnitVolume() = checkQuantityEdit(WaterInputType.SIP, 20)

    private fun checkQuantityEdit(type: WaterInputType, unit: Int) = runHistoryTest {
        val occurredAt = start + 1_234
        val createdAt = start + 2_345
        water.addWaterPortion(WaterPortion(type, 2, unit, 2L * unit), occurredAt, createdAt, zone)
        val model = model()
        collectActions(model)
        runCurrent()
        val original = model.loaded.entries.single()
        model.editWater(original)
        model.changeQuantity("5")
        runCurrent()
        assertEquals(5L * unit, model.action.value?.previewMl)
        model.confirmAction()
        runCurrent()
        assertNull(model.action.value)
        assertEquals(original.copy(quantity = 5, totalVolumeMl = 5L * unit), model.loaded.entries.single())
    }

    @Test
    fun changesTypeUsingLatestSettingsAndMovesTimeWithinStoredZoneAndDate() = runHistoryTest {
        val originalZone = ZoneId.of("America/New_York")
        val date = today.minusDays(1)
        val occurred = date.atTime(23, 58).atZone(originalZone).toInstant().toEpochMilli()
        water.addWaterPortion(WaterPortion(WaterInputType.GLASS, 2, 350, 700), occurred, clock.millis(), originalZone)
        val model = model()
        collectActions(model)
        model.selectDate(date)
        runCurrent()
        val original = model.loaded.entries.single()
        model.editWater(original)
        runCurrent()
        assertEquals("23:58", model.form.time)
        model.changeInputType(WaterInputType.SIP)
        model.changeTime("00:00")
        settings.value = WaterSettings(500, 42)
        runCurrent()
        assertEquals(84L, model.action.value?.previewMl)
        model.confirmAction()
        runCurrent()
        assertEquals(
            original.copy(
                inputType = WaterInputType.SIP,
                unitVolumeMl = 42,
                totalVolumeMl = 84,
                occurredAt = dayRangeFor(date, originalZone).startMillis,
            ),
            model.loaded.entries.single(),
        )
        val sip = model.loaded.entries.single()
        model.editWater(sip)
        model.changeInputType(WaterInputType.ML)
        model.confirmAction()
        runCurrent()
        assertEquals(
            sip.copy(inputType = WaterInputType.ML, unitVolumeMl = 1, totalVolumeMl = sip.quantity),
            model.loaded.entries.single(),
        )
    }

    @Test
    fun todayDefaultsToCurrentTimeAndRejectsFutureTimeAndFutureDateAfterClockChange() = runHistoryTest {
        var now = clock.instant()
        val deviceZone = zone
        val movingClock = object : Clock() {
            override fun instant(): Instant = now
            override fun getZone(): ZoneId = deviceZone
            override fun withZone(zone: ZoneId): Clock = fixed(now, zone)
        }
        val model = model(movingClock)
        collectActions(model)
        runCurrent()
        model.addWater()
        model.changeQuantity("100")
        runCurrent()
        assertEquals("14:00", model.form.time)
        model.changeTime("14:01")
        model.confirmAction()
        runCurrent()
        assertEquals(R.string.history_future_time, model.action.value?.error)
        assertTrue(model.loaded.entries.isEmpty())

        now = now.minusSeconds(86_400)
        model.changeTime("00:00")
        model.confirmAction()
        runCurrent()
        assertEquals(R.string.history_future_time, model.action.value?.error)
        assertTrue(model.loaded.entries.isEmpty())
    }

    @Test
    fun invalidQuantityAndTimeKeepFormOpenWithoutWriting() = runHistoryTest {
        val model = model()
        collectActions(model)
        runCurrent()
        model.addWater()
        model.changeInputType(WaterInputType.GLASS)
        val inputs = listOf(
            "" to WaterInputError.EMPTY,
            "0" to WaterInputError.NOT_POSITIVE,
            "-3" to WaterInputError.NOT_POSITIVE,
            "2,5" to WaterInputError.NOT_INTEGER,
            "abc" to WaterInputError.NOT_A_NUMBER,
            "9999999999999999999999" to WaterInputError.TOO_LARGE,
            Long.MAX_VALUE.toString() to WaterInputError.TOO_LARGE,
        )
        for ((input, error) in inputs) {
            model.changeQuantity(input)
            model.confirmAction()
            runCurrent()
            assertEquals(error, model.form.quantityError)
            assertNull(model.action.value?.previewMl)
        }
        model.changeQuantity("1")
        model.changeTime("24:00")
        model.confirmAction()
        runCurrent()
        assertEquals(R.string.history_invalid_time, model.action.value?.error)
        assertEquals(0, entries.insertCalls)
    }

    @Test
    fun failedInsertKeepsInputAndRetryIgnoresRepeatedConfirm() = runHistoryTest {
        val model = model()
        collectActions(model)
        runCurrent()
        model.addWater()
        model.changeQuantity("85")
        entries.failNextInsert = true
        repeat(5) { model.confirmAction() }
        runCurrent()
        assertEquals(1, entries.insertCalls)
        assertEquals("85", model.form.quantity)
        assertEquals(R.string.water_error_save, model.action.value?.error)
        assertTrue(model.loaded.entries.isEmpty())

        repeat(5) { model.confirmAction() }
        runCurrent()
        assertEquals(2, entries.insertCalls)
        assertEquals(85L, model.loaded.totalMl)
        assertNull(model.action.value)
    }

    @Test
    fun deleteCanBeCanceledRetriedAndReportsMissingEntry() = runHistoryTest {
        val id = water.addMilliliters(900, start, start, zone)
        goals.upsert(DailyWaterGoalEntity(today.toEpochDay(), 800))
        val originalGoals = goals.storedGoals
        val model = model()
        collectActions(model)
        runCurrent()
        val entry = model.loaded.entries.single()
        model.deleteWater(entry)
        model.dismissAction()
        runCurrent()
        assertEquals(900L, model.loaded.totalMl)

        model.deleteWater(entry)
        entries.failNextDelete = true
        repeat(5) { model.confirmAction() }
        runCurrent()
        assertEquals(1, entries.deleteCalls)
        assertEquals(R.string.history_delete_error, model.action.value?.error)
        assertEquals(900L, model.loaded.totalMl)

        model.confirmAction()
        runCurrent()
        assertEquals(0L, model.loaded.totalMl)
        assertEquals(0L, model.loaded.progress?.percentage)
        assertEquals(800L, model.loaded.progress?.remainingMl)
        assertEquals(originalGoals, goals.storedGoals)
        assertNull(model.action.value)

        model.deleteWater(entry)
        model.confirmAction()
        runCurrent()
        assertEquals(R.string.history_entry_missing, model.action.value?.error)
        assertEquals(HistoryMutation.Delete(id), model.action.value?.mutation)
    }

    private fun runHistoryTest(block: suspend TestScope.() -> Unit) = runTest {
        try {
            block()
        } finally {
            store.clear()
        }
    }

    private fun TestScope.model(timeSource: Clock = clock): HistoryViewModel =
        HistoryViewModel(water, goalRepository, settings, timeSource, observeWeightEntries = { flowOf(emptyList()) }).also {
            store.put("history", it)
            backgroundScope.launch { it.uiState.collect {} }
        }

    private val HistoryViewModel.loaded: WaterHistory.Loaded
        get() = uiState.value.history as WaterHistory.Loaded

    private val HistoryViewModel.form: WaterEntryForm
        get() = (action.value?.mutation as HistoryMutation.Save).form

    private fun TestScope.collectActions(model: HistoryViewModel) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.action.collect() }
    }

    private class TestWaterEntryDao : WaterEntryDao {
        override fun observeDailyTotals(firstDay: Long, lastDay: Long) = error("Unused statistics query")

        private val stored = MutableStateFlow<List<WaterEntryEntity>>(emptyList())
        private var nextId = 1L
        var delayedStart: Long? = null
        var failNextRead = false
        var failNextInsert = false
        var failNextDelete = false
        var insertCalls = 0
        var deleteCalls = 0

        override fun observeEntriesBetween(startInclusive: Long, endExclusive: Long) =
            stored.map { getEntriesBetween(startInclusive, endExclusive) }

        override fun observeTotalForDay(epochDay: Long) =
            observeEntriesByDay(epochDay, epochDay + 1).map { entries -> entries.sumOf { it.totalVolumeMl } }

        override fun observeEntriesByDay(startDay: Long, endDayExclusive: Long) = flow {
            if (failNextRead) {
                failNextRead = false
                error("Simulated Room read failure")
            }
            if (startDay == delayedStart) delay(1_000)
            emitAll(stored.map { entries ->
                entries.filter { it.accountingEpochDay in startDay until endDayExclusive }
                    .sortedWith(compareBy(WaterEntryEntity::occurredAt, WaterEntryEntity::id))
            })
        }

        override suspend fun getEntriesBetween(startInclusive: Long, endExclusive: Long) =
            stored.value.filter { it.occurredAt in startInclusive until endExclusive }
                .sortedWith(compareBy(WaterEntryEntity::occurredAt, WaterEntryEntity::id))

        override fun observeTotalVolumeMlBetween(startInclusive: Long, endExclusive: Long) =
            stored.map { getTotalVolumeMlBetween(startInclusive, endExclusive) }

        override suspend fun getTotalVolumeMlBetween(startInclusive: Long, endExclusive: Long) =
            getEntriesBetween(startInclusive, endExclusive).sumOf(WaterEntryEntity::totalVolumeMl)

        override suspend fun insert(entry: WaterEntryEntity): Long {
            insertCalls++
            if (failNextInsert) {
                failNextInsert = false
                error("Simulated Room insert failure")
            }
            val id = nextId++
            stored.value += entry.copy(id = id)
            return id
        }

        override suspend fun updatePortion(
            id: Long,
            inputType: WaterInputType,
            quantity: Long,
            unitVolumeMl: Int,
            totalVolumeMl: Long,
            occurredAt: Long,
            epochDay: Long?,
            zoneId: String?,
        ): Int {
            if (stored.value.none { it.id == id }) return 0
            stored.value = stored.value.map {
                if (it.id != id) it else it.copy(
                    inputType = inputType,
                    quantity = quantity,
                    unitVolumeMl = unitVolumeMl,
                    totalVolumeMl = totalVolumeMl,
                    occurredAt = occurredAt,
                    accountingEpochDay = epochDay ?: it.accountingEpochDay,
                    zoneId = zoneId ?: it.zoneId,
                )
            }
            return 1
        }

        override suspend fun deleteById(id: Long): Int {
            deleteCalls++
            if (failNextDelete) {
                failNextDelete = false
                error("Simulated Room delete failure")
            }
            val before = stored.value
            stored.value = before.filterNot { it.id == id }
            return before.size - stored.value.size
        }
    }
}
