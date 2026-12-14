package com.example.daybalance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.preferences.appSettingsDataStore
import com.example.daybalance.data.preferences.saveAccountingDays
import com.example.daybalance.data.repository.WaterGoalRepository
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.domain.time.AccountingDayRule
import com.example.daybalance.domain.time.AccountingDays
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h780dp-notnight-xhdpi")
class WaterGoalCalendarUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun seedHistory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        resetAppData(context)
        runBlocking {
            val zone = ZoneId.systemDefault()
            val rule = AccountingDayRule(date(15), LocalDate.now(zone), LocalTime.MIDNIGHT, zone)
            context.appSettingsDataStore.edit { it.saveAccountingDays(AccountingDays(rules = listOf(rule))) }
            val database = AppDatabase.getInstance(context)
            WaterGoalRepository(database.dailyWaterGoalDao()).setInitialGoal(date(2).toEpochDay(), 500, 0, 1, 500)
            val yesterday = date(14).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            WaterRepository(database.waterEntryDao()).addMilliliters(500, yesterday, yesterday, zone)
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitForText("0 / 500 мл")
    }

    @After fun closeActivity() {
        scenario?.close()
    }

    @Test fun lightThemeShowsSixWeeksAndAllStatusesAt320Dp() {
        openCalendar()
        verifyCalendar()
        screenshot("water-goal-calendar-light")
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h780dp-night-xhdpi")
    fun darkThemeShowsSixWeeksAndAllStatusesAt320Dp() {
        openCalendar()
        verifyCalendar()
        screenshot("water-goal-calendar-dark")
    }

    @Test fun calendarOpensWaterHistoryAndRestoresTheBrowsedMonth() {
        openCalendar()
        cell(14).performClick()
        waitForText("14 ноября 2026")
        waitForText("Выпито: 500 / 500 мл")

        showStatisticsCalendar()
        previousMonth("Октябрь 2026")
        previousMonth("Сентябрь 2026")
        val title = compose.onNodeWithText("Сентябрь 2026").assertIsDisplayed()
        val titleBounds = title.fetchSemanticsNode().boundsInRoot
        val cardBounds = compose.onNodeWithTag("water_goal_calendar").fetchSemanticsNode().boundsInRoot
        assertTrue(titleBounds.left >= cardBounds.left && titleBounds.right <= cardBounds.right)

        compose.onNodeWithTag("water_calendar_day_2026-09-10").performClick()
        waitForText("10 сентября 2026")
        showStatisticsCalendar("Сентябрь 2026")
        nextMonth("Октябрь 2026")
        nextMonth("Ноябрь 2026")
        compose.onNodeWithContentDescription("Следующий месяц").assertIsNotEnabled()
    }

    private fun verifyCalendar() {
        compose.onNodeWithText("Ноябрь 2026").assertIsDisplayed()
        compose.onNodeWithContentDescription("Предыдущий месяц").assertIsEnabled()
        compose.onNodeWithContentDescription("Следующий месяц").assertIsNotEnabled()
        for (index in 0..5) {
            compose.onNodeWithTag("water_calendar_week_$index").assertIsDisplayed()
        }
        for ((day, status) in listOf(1 to "Без цели", 13 to "Пропущено", 14 to "Выполнено", 15 to "Сегодня")) {
            cell(day).assertIsDisplayed().assertIsEnabled().assertContentDescriptionContains(status, substring = true)
            compose.onNode(hasText(status) and hasAnyAncestor(hasTestTag("water_goal_calendar"))).assertIsDisplayed()
        }
        cell(16).assertIsDisplayed().assertIsNotEnabled()
            .assertContentDescriptionContains("Будущий день", substring = true)
        val card = compose.onNodeWithTag("water_goal_calendar").fetchSemanticsNode().boundsInRoot
        for (day in 1..30) {
            val bounds = cell(day).fetchSemanticsNode().boundsInRoot
            assertTrue(bounds.width > 0 && bounds.height > 0)
            assertTrue(bounds.left >= card.left && bounds.right <= card.right)
            assertTrue(bounds.top >= card.top && bounds.bottom <= card.bottom)
        }
    }

    private fun previousMonth(label: String) {
        compose.onNodeWithContentDescription("Предыдущий месяц").performClick()
        waitForText(label)
    }

    private fun nextMonth(label: String) {
        compose.onNodeWithContentDescription("Следующий месяц").performClick()
        waitForText(label)
    }

    private fun openCalendar() {
        compose.onNodeWithTag("bottom_tab_history").performClick()
        showStatisticsCalendar()
    }

    private fun showStatisticsCalendar(month: String = "Ноябрь 2026") {
        compose.onNodeWithText("Статистика").performClick()
        compose.waitUntil(8_000) {
            compose.onAllNodesWithTag("statistics_water_chart").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("history_statistics_list").performScrollToIndex(3)
        waitForText(month)
        compose.onNodeWithTag("history_statistics_list").performScrollToIndex(3)
    }

    private fun waitForText(label: String) {
        compose.waitUntil(8_000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun cell(day: Int) = compose.onNodeWithTag("water_calendar_day_${date(day)}")
    private fun date(day: Int) = LocalDate.of(2026, 11, day)

    private fun screenshot(name: String) {
        val path = System.getenv("DAYBALANCE_WATER_CALENDAR_SCREENSHOTS") ?: return
        val directory = File(path).apply { mkdirs() }
        compose.waitForIdle()
        lateinit var bitmap: Bitmap
        checkNotNull(scenario).onActivity { activity ->
            val view = activity.window.decorView
            bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
        }
        File(directory, "$name.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }
}
