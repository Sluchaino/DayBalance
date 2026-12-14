package com.example.daybalance.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.dao.FoodEventDao
import com.example.daybalance.data.local.entity.FoodEventEntity
import com.example.daybalance.data.repository.FoodRepository
import com.example.daybalance.domain.model.FoodEventType
import com.example.daybalance.domain.time.AccountingDayRule
import com.example.daybalance.domain.time.AccountingDays
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FoodEventDaoTest {
    private lateinit var database: AppDatabase
    private lateinit var dao: FoodEventDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.foodEventDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun mainAndSnackEvents_areBothStored() = runTest {
        val mainId = dao.insert(event(FoodEventType.MAIN, DAY_START + 9 * HOUR + 15 * MINUTE))
        val snackId = dao.insert(event(FoodEventType.SNACK, DAY_START + 11 * HOUR + 30 * MINUTE))

        val events = dao.getEventsBetween(DAY_START, DAY_END)

        assertTrue(mainId > 0)
        assertTrue(snackId > 0)
        assertEquals(2, events.size)
        assertEquals(listOf(FoodEventType.MAIN, FoodEventType.SNACK), events.map { it.eventType })
    }

    @Test
    fun eventsAreSortedByTimeAscending() = runTest {
        dao.insert(event(FoodEventType.SNACK, DAY_START + 11 * HOUR + 30 * MINUTE))
        dao.insert(event(FoodEventType.MAIN, DAY_START + 14 * HOUR + 10 * MINUTE))
        dao.insert(event(FoodEventType.MAIN, DAY_START + 9 * HOUR + 15 * MINUTE))

        val events = dao.observeEventsBetween(DAY_START, DAY_END).first()

        assertEquals(
            listOf(
                DAY_START + 9 * HOUR + 15 * MINUTE,
                DAY_START + 11 * HOUR + 30 * MINUTE,
                DAY_START + 14 * HOUR + 10 * MINUTE,
            ),
            events.map { it.occurredAt },
        )
    }

    @Test
    fun eventsOutsideTodayAreExcluded() = runTest {
        dao.insert(event(FoodEventType.MAIN, DAY_START - 1))
        dao.insert(event(FoodEventType.SNACK, DAY_START))
        dao.insert(event(FoodEventType.MAIN, DAY_START + 1))
        dao.insert(event(FoodEventType.SNACK, DAY_END))

        val events = dao.getEventsBetween(DAY_START, DAY_END)

        assertEquals(listOf(DAY_START, DAY_START + 1), events.map { it.occurredAt })
    }

    @Test
    fun eventExactlyAtMidnightBelongsToNewDay() = runTest {
        val previousDayLastMillis = DAY_START - 1
        dao.insert(event(FoodEventType.MAIN, previousDayLastMillis))
        dao.insert(event(FoodEventType.SNACK, DAY_START))

        val events = dao.getEventsBetween(DAY_START, DAY_END)

        assertEquals(1, events.size)
        assertEquals(DAY_START, events.single().occurredAt)
        assertEquals(FoodEventType.SNACK, events.single().eventType)
    }

    @Test
    fun multipleEventsOfSameTypeAreAllowed() = runTest {
        dao.insert(event(FoodEventType.MAIN, DAY_START + 9 * HOUR))
        dao.insert(event(FoodEventType.MAIN, DAY_START + 10 * HOUR))

        val events = dao.getEventsBetween(DAY_START, DAY_END)

        assertEquals(2, events.size)
        assertEquals(2, events.count { it.eventType == FoodEventType.MAIN })
    }

    @Test
    fun emptyRangeReturnsNoEvents() = runTest {
        assertTrue(dao.getEventsBetween(DAY_START, DAY_END).isEmpty())
    }

    @Test
    fun observeEventsBetweenEmitsAfterInsert() = runTest {
        val eventsFlow = dao.observeEventsBetween(DAY_START, DAY_END)
        assertTrue(eventsFlow.first().isEmpty())

        dao.insert(event(FoodEventType.MAIN, DAY_START + 9 * HOUR))
        val events = eventsFlow.first { it.isNotEmpty() }

        assertEquals(1, events.size)
        assertEquals(FoodEventType.MAIN, events.single().eventType)
    }

    @Test
    fun historyShowsIntervalsOnlyAfterTheFirstMainAndSkipsSnacks() = runTest {
        val history = FoodRepository(dao).observeHistory(LocalDate.ofEpochDay(1))
        assertTrue(history.first().isEmpty())
        dao.insert(event(FoodEventType.SNACK, DAY_START + 11 * HOUR))
        dao.insert(event(FoodEventType.SNACK, DAY_START + 16 * HOUR))
        assertEquals(listOf(null, null), history.first().map { it.intervalSincePreviousMain })

        dao.insert(event(FoodEventType.MAIN, DAY_START + 9 * HOUR))
        assertEquals(listOf(null, null, null), history.first().map { it.intervalSincePreviousMain })

        dao.insert(event(FoodEventType.MAIN, DAY_START + 19 * HOUR))
        dao.insert(event(FoodEventType.MAIN, DAY_START + 13 * HOUR + 30 * MINUTE))
        assertEquals(listOf(null, null, 270L, null, 330L), history.first().map { it.intervalSincePreviousMain?.toMinutes() })
    }

    @Test
    fun tiedEventsUseAscendingIdsAcrossAccountingDates() = runTest {
        val time = DAY_START + 2 * HOUR
        dao.insert(event(FoodEventType.MAIN, DAY_START - HOUR))
        val first = dao.insert(event(FoodEventType.MAIN, time))
        dao.insert(event(FoodEventType.SNACK, time).copy(accountingEpochDay = 0))
        dao.insert(event(FoodEventType.MAIN, time).copy(accountingEpochDay = 0))
        val last = dao.insert(event(FoodEventType.MAIN, time))

        val entries = FoodRepository(dao).observeHistory(LocalDate.ofEpochDay(1)).first()
        assertEquals(listOf(first, last), entries.map { it.event.id })
        assertEquals(listOf(180L, 0L), entries.map { it.intervalSincePreviousMain?.toMinutes() })
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun openHistoryUpdatesWhenAPredecessorOutsideTheVisibleDayChanges() = runTest {
        val repository = FoodRepository(dao)
        val date = LocalDate.ofEpochDay(1)
        val selected = DAY_START + HOUR
        val selectedId = dao.insert(event(FoodEventType.MAIN, selected))
        val history = repository.observeHistory(date).produceIn(backgroundScope)
        suspend fun assertInterval(expectedMinutes: Long?) {
            val row = history.receive().single()
            assertEquals(selectedId, row.event.id)
            assertEquals(expectedMinutes, row.intervalSincePreviousMain?.toMinutes())
        }

        assertInterval(null)
        val earlier = dao.insert(event(FoodEventType.MAIN, selected - 26 * HOUR))
        assertInterval(1560L)
        val backdated = dao.insert(event(FoodEventType.MAIN, DAY_START - HOUR))
        assertInterval(120L)
        assertTrue(repository.updateEvent(backdated, FoodEventType.MAIN, DAY_START - 2 * HOUR))
        assertInterval(180L)
        assertTrue(repository.updateEvent(backdated, FoodEventType.SNACK, DAY_START - 2 * HOUR))
        assertInterval(1560L)
        assertTrue(repository.updateEvent(backdated, FoodEventType.MAIN, DAY_START - 2 * HOUR))
        assertInterval(180L)
        assertTrue(repository.updateEvent(backdated, FoodEventType.MAIN, DAY_END + HOUR, date.plusDays(1), ZoneOffset.UTC))
        assertInterval(1560L)
        val moved = repository.observeHistory(date.plusDays(1)).first().single()
        assertEquals(backdated, moved.event.id)
        assertEquals(24L, moved.intervalSincePreviousMain?.toHours())
        assertTrue(repository.deleteEvent(earlier))
        assertInterval(null)
    }

    @Test
    fun intervalCrossesConfiguredDayBoundaryAndZonesByActualTime() = runTest {
        val repository = FoodRepository(dao)
        val date = LocalDate.of(2026, 1, 2)
        val zone = ZoneId.of("Europe/Moscow")
        val days = AccountingDays(rules = listOf(AccountingDayRule(date.minusDays(1), date.minusDays(1), LocalTime.of(4, 0), zone)))
        val earlier = date.atTime(3, 30).atZone(zone).toInstant()
        val later = date.atTime(4, 10).atZone(zone).toInstant()
        val earlierDay = days.dayAt(earlier, zone).range.date
        val laterDay = days.dayAt(later, zone).range.date
        assertEquals(date.minusDays(1), earlierDay)
        assertEquals(date, laterDay)
        val newZone = ZoneId.of("America/New_York")
        repository.addEvent(FoodEventType.MAIN, earlier.toEpochMilli(), earlier.toEpochMilli(), zone, earlierDay)
        repository.addEvent(FoodEventType.MAIN, later.toEpochMilli(), later.toEpochMilli(), newZone, laterDay)

        val result = repository.observeHistory(date).first().single()
        assertEquals(LocalTime.of(20, 10), result.event.localTime)
        assertEquals(40L, result.intervalSincePreviousMain?.toMinutes())
    }

    @Test
    fun daylightSavingGapAndOverlapUseElapsedTime() = runTest {
        val repository = FoodRepository(dao)
        val zone = ZoneId.of("Europe/Berlin")
        suspend fun insertAt(timestamp: String) {
            val millis = Instant.parse(timestamp).toEpochMilli()
            repository.addEvent(FoodEventType.MAIN, millis, millis, zone)
        }
        insertAt("2026-03-29T00:30:00Z")
        insertAt("2026-03-29T01:30:00Z")
        insertAt("2026-10-25T00:30:00Z")
        insertAt("2026-10-25T01:30:00Z")

        val spring = repository.observeHistory(LocalDate.of(2026, 3, 29)).first()
        assertEquals(listOf(LocalTime.of(1, 30), LocalTime.of(3, 30)), spring.map { it.event.localTime })
        assertEquals(60L, spring.last().intervalSincePreviousMain?.toMinutes())
        val autumn = repository.observeHistory(LocalDate.of(2026, 10, 25)).first()
        assertEquals(listOf(LocalTime.of(2, 30), LocalTime.of(2, 30)), autumn.map { it.event.localTime })
        assertEquals(60L, autumn.last().intervalSincePreviousMain?.toMinutes())
    }

    @Test
    fun longHistoryReturnsOnlyTheSelectedDayWithItsPredecessor() = runTest {
        val mainAt = DAY_START - 2000 * HOUR
        database.withTransaction {
            dao.insert(event(FoodEventType.MAIN, mainAt))
            repeat(3999) { index ->
                dao.insert(event(FoodEventType.SNACK, mainAt + (index + 1) * 30 * MINUTE))
            }
            dao.insert(event(FoodEventType.MAIN, DAY_START))
        }

        val entry = FoodRepository(dao).observeHistory(LocalDate.ofEpochDay(1)).first().single()
        assertEquals(2000L, entry.intervalSincePreviousMain?.toHours())
    }

    private fun event(type: FoodEventType, occurredAt: Long): FoodEventEntity =
        FoodEventEntity(
            eventType = type,
            occurredAt = occurredAt,
            createdAt = occurredAt,
            accountingEpochDay = Math.floorDiv(occurredAt, 24 * HOUR),
            zoneId = "UTC",
        )

    private companion object {
        const val HOUR = 3_600_000L
        const val MINUTE = 60_000L
        const val DAY_START = 24 * HOUR
        const val DAY_END = DAY_START + 24 * HOUR
    }
}
