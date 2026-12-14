package com.example.daybalance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.repository.FoodRepository
import com.example.daybalance.domain.model.FoodEventType
import com.example.daybalance.ui.history.historyDateFormatter
import java.io.File
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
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
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h800dp-notnight-xhdpi")
class FoodHistoryUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val context by lazy { ApplicationProvider.getApplicationContext<Context>() }
    private val database by lazy { AppDatabase.getInstance(context) }
    private val food by lazy { FoodRepository(database.foodEventDao()) }
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.now(zone)
    private val yesterday = today.minusDays(1)

    @Before
    fun resetState() {
        resetAppData(context)
        waitForText("0 мл")
    }

    @Test
    fun pastDayShowsSortedEventsAndCanAddASnack() {
        runBlocking {
            seed(yesterday, 14, 10)
            seed(yesterday, 9, 15)
            seed(yesterday, 11, 30, FoodEventType.SNACK)
            seed(yesterday, 17, 20, FoodEventType.SNACK)
        }
        openFood()
        waitForText("За этот день событий пока нет")
        composeRule.onNodeWithText(historyDateFormatter.format(today)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Следующий день").assertIsNotEnabled()
        previousDay()
        waitForText("09:15 — Поел")
        composeRule.onNodeWithText("17:20 — Перекус").assertIsDisplayed()
        saveScreenshot("food-history-light")

        composeRule.onNodeWithText("Добавить событие").performClick()
        val time = composeRule.onNodeWithTag("food_history_time")
        time.assertTextContains("12:00")
        composeRule.onNodeWithText("Перекус").performClick()
        time.performTextReplacement("15:45")
        saveScreenshot("food-add-light", dialog = true)
        composeRule.onNodeWithText("Сохранить").performClick()
        waitForText("15:45 — Перекус")

        composeRule.onNodeWithContentDescription("Следующий день").performClick()
        waitForText("За этот день событий пока нет")
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-notnight-xhdpi")
    fun intervalsAreDisplayedOnlyUnderLaterMainMealsOnSmallLightScreen() {
        runBlocking {
            seed(yesterday, 9, 0)
            seed(yesterday, 11, 0, FoodEventType.SNACK)
            seed(yesterday, 13, 30)
            seed(yesterday, 16, 0, FoodEventType.SNACK)
            seed(yesterday, 19, 0)
        }
        openFood()
        previousDay()
        waitForText("С предыдущего приёма: 4 ч 30 мин")
        composeRule.onNodeWithText("С предыдущего приёма: 4 ч 30 мин").assertIsDisplayed()
        saveScreenshot("food-interval-light-small")
        composeRule.onNodeWithTag("food_history_list").performScrollToIndex(4)
        composeRule.onNodeWithText("С предыдущего приёма: 5 ч 30 мин").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-notnight-xhdpi")
    fun calendarChoosesEarlierDateAndDisablesTomorrow() {
        openFood()
        composeRule.onNodeWithContentDescription("Выбрать дату", substring = true).performClick()
        val calendar = hasTestTag("food_history_calendar")
        composeRule.onNode(calendar).assertIsDisplayed()
        val tomorrow = today.plusDays(1)
        when {
            tomorrow.year != today.year ->
                composeRule.onNodeWithContentDescription("Перейти к следующему месяцу").assertIsNotEnabled()
            tomorrow.month != today.month -> {
                composeRule.onNodeWithContentDescription("Перейти к следующему месяцу").performClick()
                composeRule.onNode(calendarDay(tomorrow) and hasAnyAncestor(calendar)).assertIsNotEnabled()
                composeRule.onNodeWithContentDescription("Перейти к предыдущему месяцу").performClick()
            }
            else -> composeRule.onNode(calendarDay(tomorrow) and hasAnyAncestor(calendar)).assertIsNotEnabled()
        }
        saveScreenshot("food-calendar-light", dialog = true)
        composeRule.onNodeWithContentDescription("Перейти к предыдущему месяцу").performClick()
        val chosen = today.minusMonths(1).withDayOfMonth(15)
        composeRule.onNode(calendarDay(chosen) and hasAnyAncestor(calendar)).performClick()
        composeRule.onNodeWithText("Выбрать").performClick()
        composeRule.onNodeWithText(historyDateFormatter.format(chosen)).assertIsDisplayed()
        waitForText("За этот день событий пока нет")
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-night-xhdpi")
    fun longDayScrollsToLastEntryOnSmallDarkScreen() {
        runBlocking {
            seed(yesterday.minusDays(2), 20, 0)
            repeat(200) { minute -> seed(yesterday, minute / 60, minute % 60) }
        }
        openFood()
        previousDay()
        val first = yesterday.atStartOfDay(zone).toInstant()
        val previous = yesterday.minusDays(2).atTime(20, 0).atZone(zone).toInstant()
        val elapsed = Duration.between(previous, first)
        val interval = "С предыдущего приёма: ${elapsed.toHours()} ч ${elapsed.toMinutes() % 60} мин"
        waitForText(interval)
        composeRule.onNodeWithText(interval).assertIsDisplayed()
        saveScreenshot("food-history-dark-small")
        composeRule.onNodeWithTag("food_history_list").performScrollToIndex(199)
        composeRule.onNodeWithText("03:19 — Поел").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-night-xhdpi")
    fun editingAndDeletingTodayRefreshesHomeCardAndCancelKeepsEvent() {
        val id = runBlocking { seed(today, 0, 0) }
        openFood()
        waitForText("00:00 — Поел")
        entryAction(id, "Редактировать")
        composeRule.onNodeWithText("Редактировать событие питания").assertIsDisplayed()
        saveScreenshot("food-edit-dark", dialog = true)
        composeRule.onNodeWithText("Перекус").performClick()
        composeRule.onNodeWithText("Сохранить").performClick()
        waitForText("00:00 — Перекус")
        openToday()
        waitForText("00:00 — Перекус")
        composeRule.onNodeWithText("00:00 — Перекус").performScrollTo().assertIsDisplayed()

        openFood()
        waitForText("00:00 — Перекус")
        entryAction(id, "Удалить")
        composeRule.onNodeWithText("Удалить это событие питания?").assertIsDisplayed()
        saveScreenshot("food-delete-dark", dialog = true)
        composeRule.onNodeWithText("Отмена").performClick()
        composeRule.onNodeWithText("00:00 — Перекус").assertIsDisplayed()
        entryAction(id, "Удалить")
        composeRule.onNodeWithText("Удалить").performClick()
        waitForText("За этот день событий пока нет")
        openToday()
        waitForText("Сегодня событий пока нет")
        composeRule.onNodeWithText("Сегодня событий пока нет").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun realRoomInsertFailureKeepsTheFormAndRetrySavesOnce() {
        openFood()
        previousDay()
        waitForText("За этот день событий пока нет")
        composeRule.onNodeWithText("Добавить событие").performClick()
        val time = composeRule.onNodeWithTag("food_history_time")
        time.performTextReplacement("13:00")
        runBlocking {
            withContext(Dispatchers.IO) {
                database.openHelper.writableDatabase.execSQL(
                    "CREATE TRIGGER fail_food_insert BEFORE INSERT ON food_events " +
                        "BEGIN SELECT RAISE(ABORT, 'test insert failure'); END",
                )
            }
        }
        try {
            composeRule.onNodeWithText("Сохранить").performClick()
            waitForText("Не удалось сохранить событие питания. Попробуйте ещё раз.")
            time.assertTextContains("13:00")
            assertTrue(runBlocking { food.observeEvents(yesterday).first().isEmpty() })
        } finally {
            runBlocking {
                withContext(Dispatchers.IO) {
                    database.openHelper.writableDatabase.execSQL("DROP TRIGGER IF EXISTS fail_food_insert")
                }
            }
        }
        composeRule.onNodeWithText("Сохранить").performClick()
        waitForText("13:00 — Поел")
        assertEquals(1, runBlocking { food.observeEvents(yesterday).first().size })
    }

    private fun openFood() {
        composeRule.onNodeWithTag("bottom_tab_history").performClick()
        composeRule.onNodeWithTag("history_tab_food").performClick()
    }

    private fun openToday() = composeRule.onNodeWithTag("bottom_tab_today").performClick()

    private fun previousDay() = composeRule.onNodeWithContentDescription("Предыдущий день").performClick()

    private fun entryAction(id: Long, action: String) {
        composeRule.onNodeWithTag("food_event_actions_$id").performClick()
        composeRule.onNodeWithText(action).performClick()
    }

    private fun waitForText(text: String) {
        try {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (timeout: ComposeTimeoutException) {
            throw AssertionError("Не найдено «$text»\n${composeRule.onRoot().printToString()}", timeout)
        }
    }

    private fun calendarDay(date: LocalDate): SemanticsMatcher {
        val dateLabel = historyDateFormatter.format(date)
        val datePattern = Regex("(?<!\\d)${Regex.escape(dateLabel)}(?!\\d)")
        return SemanticsMatcher("день $dateLabel") { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                .any { datePattern.containsMatchIn(it.text) }
        }
    }

    private suspend fun seed(date: LocalDate, hour: Int, minute: Int, type: FoodEventType = FoodEventType.MAIN): Long {
        val millis = date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
        return food.addEvent(type, millis, millis, zone)
    }

    private fun saveScreenshot(name: String, dialog: Boolean = false) {
        val path = System.getenv("DAYBALANCE_FOOD_HISTORY_SCREENSHOTS") ?: return
        val directory = File(path).apply { mkdirs() }
        val bitmap = composeRule.runOnIdle {
            val activityView = composeRule.activity.window.decorView
            val view = if (dialog) {
                WindowInspector.getGlobalWindowViews().single { it !== activityView && it.isShown }
            } else {
                activityView
            }
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        File(directory, "$name.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
