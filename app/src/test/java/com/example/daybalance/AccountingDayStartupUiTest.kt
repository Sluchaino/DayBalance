package com.example.daybalance

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.preferences.appSettingsDataStore
import com.example.daybalance.data.preferences.saveAccountingDays
import com.example.daybalance.domain.time.AccountingDays
import com.example.daybalance.domain.time.DeviceClock
import com.example.daybalance.ui.history.historyDateFormatter
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h700dp-notnight-xhdpi")
class AccountingDayStartupUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun damagedStartupScheduleHasNoDefaultDayAndHistoryLoadsAfterRetry() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        resetAppData(context)
        val now = DeviceClock.instant()
        val zone = DeviceClock.zone
        val rules = AccountingDays().changeTime(now.minus(5, ChronoUnit.DAYS), LocalTime.of(4, 0), zone)
            .reconcile(now, zone)
        val today = rules.dayAt(now, zone).range.date
        val timeKey = stringPreferencesKey("dayStartTime")
        runBlocking {
            context.appSettingsDataStore.edit {
                it.saveAccountingDays(rules)
                it.remove(timeKey)
            }
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(8_000) {
                compose.onAllNodesWithText("Не удалось загрузить расписание учётных дней.")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("water_quick_glass").assertDoesNotExist()
            compose.onNodeWithTag("bottom_tab_history").performClick()
            compose.onNodeWithTag("accounting_day_retry").assertIsDisplayed()
            compose.onNodeWithTag("water_history").assertDoesNotExist()
            runBlocking {
                context.appSettingsDataStore.edit {
                    assertNull(it[timeKey])
                    it[timeKey] = "04:00"
                }
            }
            compose.onNodeWithTag("accounting_day_retry").performClick()
            compose.waitUntil(8_000) {
                compose.onAllNodesWithText("Выпито: 0 мл").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(historyDateFormatter.format(today)).assertIsDisplayed()
            compose.onNodeWithText("Добавить воду").assertIsEnabled()
        }
    }
}
