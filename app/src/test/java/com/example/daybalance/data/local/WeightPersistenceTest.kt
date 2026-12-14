package com.example.daybalance.data.local

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.dao.WeightHistoryEditResult
import com.example.daybalance.data.repository.WeightRepository
import com.example.daybalance.domain.weight.WeeklyWeightStatistics
import com.example.daybalance.domain.weight.WeightAnalytics
import com.example.daybalance.domain.weight.WeightPeriod
import java.time.Instant
import java.time.LocalDate
import java.util.TimeZone
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WeightPersistenceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val date = LocalDate.of(2026, 12, 9)
    private val time = Instant.parse("2026-12-08T22:00:00Z")

    @Test
    fun reopeningRoomAndChangingZonePreserveDateAndCreationTime() = runBlocking {
        val name = "weight-persistence.db"
        val originalZone = TimeZone.getDefault()
        context.deleteDatabase(name)
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Moscow"))
            val saved = Room.databaseBuilder(context, AppDatabase::class.java, name).build().withDatabase { db ->
                val repository = WeightRepository(db.weightEntryDao())
                repository.save(date, 78_500, time)
                checkNotNull(repository.observeEntry(date).first())
            }
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            Room.databaseBuilder(context, AppDatabase::class.java, name).build().withDatabase { db ->
                val repository = WeightRepository(db.weightEntryDao())
                assertEquals(saved, repository.observeEntry(date).first())
                assertNull(repository.observeEntry(date.minusDays(1)).first())
                assertEquals(78_500, saved.weightGrams)
                assertEquals(time, saved.occurredAt)
                assertEquals(date, saved.measurementDate)
            }
        } finally {
            context.deleteDatabase(name)
            TimeZone.setDefault(originalZone)
        }
    }

    @Test
    fun concurrentSavesKeepOneRowAndTheOriginalIdentity() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build().withDatabase { db ->
            val repository = WeightRepository(db.weightEntryDao())
            repository.save(date, 78_000, time)
            val original = checkNotNull(repository.observeEntry(date).first())
            coroutineScope {
                (1..12).map { delta ->
                    async { repository.save(date, 78_000 + delta * 100, time.plusSeconds(delta.toLong())) }
                }.awaitAll()
            }
            val rows = db.weightEntryDao().observeSummary(date.toEpochDay()).first()
            assertEquals(1, rows.size)
            val updated = checkNotNull(repository.observeEntry(date).first())
            assertEquals(original.id, updated.id)
            assertEquals(original.occurredAt, updated.occurredAt)
            assertTrue(updated.weightGrams in 78_100..79_200)
        }
    }

    @Test
    fun summaryUsesMeasurementDatesAndRecalculatesAcrossMissingDays() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build().withDatabase { db ->
            val repository = WeightRepository(db.weightEntryDao())
            assertNull(repository.observeSummary(date).first().latest)
            repository.save(date, 78_500, time)
            assertNull(repository.observeSummary(date).first().changeGrams)
            val past = date.minusDays(4)
            repository.save(past, 78_000, time.plusSeconds(60))
            assertNull(repository.observeEntry(date.minusDays(1)).first())
            assertEquals(500, repository.observeSummary(date).first().changeGrams)
            val earlier = checkNotNull(repository.observeEntry(past).first())
            assertTrue(repository.edit(earlier.id, 78_500))
            assertEquals(0, repository.observeSummary(date).first().changeGrams)
            assertTrue(repository.edit(earlier.id, 79_000))
            val changed = repository.observeSummary(date).first()
            assertEquals(-500, changed.changeGrams)
            assertEquals(date, changed.latest?.measurementDate)
            assertEquals(earlier.occurredAt, changed.previous?.occurredAt)
            assertTrue(repository.delete(checkNotNull(changed.latest).id))
            val remaining = repository.observeSummary(date).first()
            assertEquals(earlier.id, remaining.latest?.id)
            assertNull(remaining.todayEntry)
            assertNull(remaining.changeGrams)
            assertTrue(repository.delete(earlier.id))
            assertNull(repository.observeSummary(date).first().latest)
        }
    }

    @Test
    fun openFlowsReceiveBothDatesAndWeeklyStatisticsAfterMoves() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build().withDatabase { db ->
            val repository = WeightRepository(db.weightEntryDao())
            val sameWeek = date.minusDays(1)
            val previousWeek = date.minusDays(3)
            val currentBaseline = date.minusDays(2)
            val previousBaseline = date.minusDays(4)
            repository.save(date, 80_000, time)
            repository.save(currentBaseline, 76_000, time)
            repository.save(previousBaseline, 72_000, time)
            val original = checkNotNull(repository.observeEntry(date).first())

            withTimeout(5_000) {
                val sourceReady = CompletableDeferred<Unit>()
                val destinationReady = CompletableDeferred<Unit>()
                val historyReady = CompletableDeferred<Unit>()
                val historyMoved = CompletableDeferred<Unit>()
                val source = async {
                    repository.observeEntry(date).onEach { sourceReady.complete(Unit) }.take(2).toList()
                }
                val destination = async {
                    repository.observeEntry(sameWeek).onEach { destinationReady.complete(Unit) }.take(2).toList()
                }
                val history = async {
                    repository.observeHistory().onEach { entries ->
                        historyReady.complete(Unit)
                        if (entries.last().measurementDate == sameWeek) historyMoved.complete(Unit)
                    }.take(3).toList()
                }
                sourceReady.await()
                destinationReady.await()
                historyReady.await()
                assertEquals(WeightHistoryEditResult.Saved, repository.editHistory(original, sameWeek, 99_000))
                val moved = original.copy(measurementDate = sameWeek)
                assertEquals(listOf(original, null), source.await())
                assertEquals(listOf(null, moved), destination.await())
                historyMoved.await()
                assertEquals(WeightHistoryEditResult.Saved, repository.editHistory(moved, previousWeek, 99_000))

                val snapshots = history.await()
                assertEquals(listOf(previousBaseline, currentBaseline, date), snapshots[0].map { it.measurementDate })
                assertEquals(listOf(previousBaseline, currentBaseline, sameWeek), snapshots[1].map { it.measurementDate })
                assertEquals(listOf(previousBaseline, previousWeek, currentBaseline), snapshots[2].map { it.measurementDate })
                val unchanged = WeeklyWeightStatistics(2, 1, 78_000, 72_000, 6_000)
                assertEquals(
                    listOf(unchanged, unchanged, WeeklyWeightStatistics(1, 2, 76_000, 76_000, 0)),
                    snapshots.map { WeightAnalytics(it, date).statistics },
                )
                assertEquals(original.copy(measurementDate = previousWeek), snapshots.last()[1])
                val weeks = WeightAnalytics(snapshots.last(), date).weeks(WeightPeriod.ALL)
                assertEquals(listOf(1, 2), weeks.map { it.count })
                assertEquals(listOf(76_000, 76_000), weeks.map { it.displayAverageGrams })
            }
        }
    }

    @Test
    fun concurrentMovesToOneDateKeepTheLosingMeasurementInPlace() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build().withDatabase { db ->
            val repository = WeightRepository(db.weightEntryDao())
            val former = date.minusDays(1)
            val target = date.minusDays(2)
            repository.save(date, 78_500, time)
            repository.save(former, 79_000, time)
            val originals = repository.observeHistory().first()
            val results = originals.map { entry ->
                async { repository.editHistory(entry, target, entry.weightGrams) }
            }.awaitAll()
            assertEquals(setOf(WeightHistoryEditResult.Saved, WeightHistoryEditResult.DateOccupied), results.toSet())
            val winner = originals[results.indexOf(WeightHistoryEditResult.Saved)]
            val loser = originals[results.indexOf(WeightHistoryEditResult.DateOccupied)]
            assertEquals(listOf(winner.copy(measurementDate = target), loser), repository.observeHistory().first())
        }
    }

    @Test
    fun occupiedDateAndUnchangedSaveLeaveBothRowsIntact() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build().withDatabase { db ->
            val repository = WeightRepository(db.weightEntryDao())
            val occupied = date.minusDays(1)
            repository.save(date, 78_500, time)
            repository.save(occupied, 79_000, time.minusSeconds(60))
            val before = repository.observeHistory().first()
            val original = before.last()
            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER reject_weight_update BEFORE UPDATE ON weight_entries " +
                    "BEGIN SELECT RAISE(ABORT, 'unexpected update'); END",
            )
            assertEquals(WeightHistoryEditResult.DateOccupied, repository.editHistory(original, occupied, 78_500))
            assertEquals(WeightHistoryEditResult.Saved, repository.editHistory(original, date, 78_500))
            assertEquals(before, repository.observeHistory().first())
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_weight_update")
            assertTrue(repository.edit(original.id, 77_500))
            assertEquals(WeightHistoryEditResult.Saved, repository.editHistory(original, date, 78_500))
            assertEquals(original.copy(weightGrams = 77_500), repository.observeEntry(date).first())
        }
    }

    @Test
    fun failedUpdateRollsBackAndSuccessfulRetrySurvivesReopen() = runBlocking {
        val name = "weight-move-persistence.db"
        val destination = date.minusDays(1)
        context.deleteDatabase(name)
        try {
            val expected = Room.databaseBuilder(context, AppDatabase::class.java, name).build().withDatabase { db ->
                val repository = WeightRepository(db.weightEntryDao())
                repository.save(date, 78_500, time)
                val original = checkNotNull(repository.observeEntry(date).first())
                db.openHelper.writableDatabase.execSQL(
                    "CREATE TRIGGER fail_weight_move AFTER UPDATE OF measurementDate ON weight_entries " +
                        "BEGIN SELECT RAISE(ABORT, 'test move failure'); END",
                )
                try {
                    repository.editHistory(original, destination, 78_500)
                    fail("The SQLite failure must reach the caller")
                } catch (_: SQLiteConstraintException) {
                    assertEquals(listOf(original), repository.observeHistory().first())
                }
                db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_weight_move")
                assertEquals(WeightHistoryEditResult.Saved, repository.editHistory(original, destination, 78_500))
                original.copy(measurementDate = destination)
            }
            Room.databaseBuilder(context, AppDatabase::class.java, name).build().withDatabase { db ->
                val repository = WeightRepository(db.weightEntryDao())
                assertEquals(listOf(expected), repository.observeHistory().first())
                assertNull(repository.observeEntry(date).first())
                assertEquals(expected, repository.observeEntry(destination).first())
                val analytics = WeightAnalytics(repository.observeHistory().first(), date)
                assertEquals(78_500, analytics.initialGrams)
                assertEquals(78_500, analytics.latestGrams)
                assertEquals(0, analytics.changeGrams)
                val week = analytics.weeks(WeightPeriod.ALL).last()
                assertTrue(destination in week.monday..week.sunday)
                assertEquals(78_500, week.displayAverageGrams)
                assertEquals(1, week.count)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private suspend fun <T> AppDatabase.withDatabase(block: suspend (AppDatabase) -> T): T =
        try {
            block(this)
        } finally {
            close()
        }
}
