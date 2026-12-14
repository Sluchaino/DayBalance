package com.example.daybalance.ui.accounting

import com.example.daybalance.data.preferences.AccountingDayState
import com.example.daybalance.domain.time.AccountingDayRule
import com.example.daybalance.domain.time.AccountingDays
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountingDayLoaderTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-10T02:00:00Z"), ZoneOffset.UTC)
    private val date = clock.instant().atZone(clock.zone).toLocalDate().minusDays(1)
    private val rule = AccountingDayRule(date, date, LocalTime.of(4, 0), clock.zone)
    private val day = AccountingDayState(AccountingDays(listOf(rule)), clock.instant(), clock.zone)

    @Test
    fun firstReadErrorHasNoDayAndNeverSubstitutesMidnight() = runTest {
        val loader = AccountingDayLoader(backgroundScope, { flow { throw IOException() } }, { day })
        runCurrent()

        assertEquals(AccountingDayLoadStatus.ERROR, loader.state.value.status)
        assertNull(loader.state.value.last)
        assertFalse(loader.state.value.canWrite)
    }

    @Test
    fun retryLoadsTheSavedNonMidnightDay() = runTest {
        var readable = false
        val loader = AccountingDayLoader(backgroundScope, {
            flow {
                if (!readable) throw IOException()
                emit(day)
                awaitCancellation()
            }
        }, { day })
        runCurrent()
        readable = true
        loader.retry()
        assertEquals(AccountingDayLoadStatus.LOADING, loader.state.value.status)
        runCurrent()

        assertTrue(loader.state.value.canWrite)
        assertEquals(date, loader.state.value.last?.range?.date)
        assertEquals(rule.start.toEpochMilli(), loader.state.value.last?.range?.startMillis)
    }

    @Test
    fun sequentialFailuresAllowOneNewAttemptForEachRetry() = runTest {
        var attempts = 0
        val loader = AccountingDayLoader(backgroundScope, {
            flow {
                attempts++
                throw IOException()
            }
        }, { day })
        runCurrent()
        repeat(4) { index ->
            assertEquals(index + 1, attempts)
            assertEquals(AccountingDayLoadStatus.ERROR, loader.state.value.status)
            loader.retry()
            runCurrent()
        }
        assertEquals(5, attempts)
        assertEquals(AccountingDayLoadStatus.ERROR, loader.state.value.status)
    }

    @Test
    fun aLateReadErrorKeepsTheLastDayAcrossFailedRetries() = runTest {
        val fail = CompletableDeferred<Unit>()
        var attempts = 0
        val loader = AccountingDayLoader(backgroundScope, {
            flow {
                if (++attempts == 1) {
                    emit(day)
                    fail.await()
                }
                throw IOException()
            }
        }, { day })
        runCurrent()
        assertSame(day, loader.state.value.last)
        fail.complete(Unit)
        runCurrent()
        assertEquals(AccountingDayLoad(AccountingDayLoadStatus.ERROR, day), loader.state.value)
        loader.retry()
        assertEquals(AccountingDayLoad(AccountingDayLoadStatus.LOADING, day), loader.state.value)
        runCurrent()
        assertEquals(AccountingDayLoad(AccountingDayLoadStatus.ERROR, day), loader.state.value)
    }

    @Test
    fun rapidlyTappingRetryStartsOnlyOneNewSubscription() = runTest {
        val release = CompletableDeferred<Unit>()
        var attempts = 0
        var active = 0
        val loader = AccountingDayLoader(backgroundScope, {
            flow {
                assertEquals(0, active)
                active++
                try {
                    if (++attempts == 1) throw IOException()
                    release.await()
                    emit(day)
                    awaitCancellation()
                } finally {
                    active--
                }
            }
        }, { day })
        runCurrent()
        repeat(10) { loader.retry() }
        runCurrent()
        repeat(10) { loader.retry() }
        assertEquals(AccountingDayLoadStatus.LOADING, loader.state.value.status)
        assertEquals(2, attempts)
        assertEquals(1, active)
        release.complete(Unit)
        runCurrent()
        assertTrue(loader.state.value.canWrite)
    }

    @Test
    fun cancellationFromReadingIsNotReportedAsALoadError() = runTest {
        val loader = AccountingDayLoader(backgroundScope, {
            flow { throw CancellationException("Interrupted read") }
        }, { day })
        runCurrent()
        assertEquals(AccountingDayLoad(AccountingDayLoadStatus.LOADING), loader.state.value)
    }

    @Test
    fun screenCollectorsReuseOneObservationAndLeaveItWhenOwnerIsCleared() = runTest {
        var starts = 0
        var stops = 0
        val owner = backgroundScope.launch { awaitCancellation() }
        val loader = AccountingDayLoader(
            CoroutineScope(backgroundScope.coroutineContext + owner),
            {
                flow {
                    starts++
                    try {
                        emit(day)
                        awaitCancellation()
                    } finally {
                        stops++
                    }
                }
            },
            { day },
        )
        repeat(3) {
            val today = backgroundScope.launch { loader.state.collect {} }
            val history = backgroundScope.launch { loader.state.collect {} }
            runCurrent()
            today.cancelAndJoin()
            history.cancelAndJoin()
        }
        assertEquals(1, starts)
        assertEquals(0, stops)
        owner.cancelAndJoin()
        assertEquals(1, stops)
        assertTrue(loader.state.value.canWrite)
    }

    @Test
    fun failedFreshReadBlocksWritesUntilAnExplicitRecovery() = runTest {
        var readable = false
        var reads = 0
        val loader = AccountingDayLoader(backgroundScope, {
            flow {
                emit(day)
                awaitCancellation()
            }
        }, {
            reads++
            if (!readable) throw IOException()
            day
        })
        runCurrent()
        assertTrue(runCatching { loader.readForWrite(clock) }.exceptionOrNull() is IOException)
        assertEquals(AccountingDayLoad(AccountingDayLoadStatus.ERROR, day), loader.state.value)
        readable = true
        assertTrue(runCatching { loader.readForWrite(clock) }.exceptionOrNull() is IllegalStateException)
        assertEquals(1, reads)
        loader.retry()
        runCurrent()
        assertSame(day, loader.readForWrite(clock))
        assertEquals(2, reads)
    }
}
