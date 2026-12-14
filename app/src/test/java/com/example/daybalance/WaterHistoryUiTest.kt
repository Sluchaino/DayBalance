package com.example.daybalance

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.local.entity.DailyWaterGoalEntity
import com.example.daybalance.data.local.entity.toEntity
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.progression.ProgressionConfig
import com.example.daybalance.domain.water.WaterPortion
import com.example.daybalance.domain.water.WaterSettings
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h800dp-notnight-xxhdpi")
class WaterHistoryUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val context by lazy { ApplicationProvider.getApplicationContext<android.content.Context>() }
    private val database by lazy { AppDatabase.getInstance(context) }
    private val water by lazy { WaterRepository(database.waterEntryDao()) }
    private val today = LocalDate.now()

    @Before
    fun resetState() {
        resetAppData(context)
        waitForText("0 мл")
    }

    @Test
    fun todayShowsOriginalPortionsAndUpdatesWhileHistoryIsOpen() {
        runBlocking {
            database.dailyWaterGoalDao().upsert(DailyWaterGoalEntity(today.toEpochDay(), 1_000))
            addPortion(WaterInputType.GLASS, 1, 350, 9, 15)
            addPortion(WaterInputType.SIP, 3, 20, 11, 30)
            addPortion(WaterInputType.GLASS, 1, 350, 15, 45)
            water.addMilliliters(180, at(13, 20), at(13, 20))
            AppSettingsStore.getInstance(context).saveWaterSettings(WaterSettings(400, 30))
        }
        openHistory()
        waitForText("Выпито: 940 / 1000 мл")
        composeRule.onNodeWithText(dateText(today)).assertIsDisplayed()
        composeRule.onNodeWithText("Выполнение: 94%").assertIsDisplayed()
        composeRule.onNodeWithText("3 глотка").assertIsDisplayed()
        composeRule.onNodeWithText("60 мл").assertIsDisplayed()
        composeRule.onNodeWithText("Миллилитры").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Следующий день").assertIsNotEnabled()
        saveScreenshot("history-light")

        runBlocking { addPortion(WaterInputType.GLASS, 1, 400, 16, 0) }
        waitForText("Выпито: 1340 / 1000 мл")
        composeRule.onNodeWithText("Выполнение: 134%").assertIsDisplayed()
        composeRule.onNodeWithText("400 мл").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Предыдущий день").performClick()
        waitForText("За этот день нет записей")
        composeRule.onNodeWithText("Выпито: 0 мл").assertIsDisplayed()
        composeRule.onNodeWithText("Выполнение:", substring = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-notnight-xhdpi")
    fun calendarOnSmallScreenChoosesAPreviousMonthAndDisablesFutureDates() {
        openHistory()
        composeRule.onNodeWithContentDescription("Выбрать дату", substring = true).performClick()
        val calendar = hasTestTag("water_history_calendar")
        composeRule.onNode(calendar).assertIsDisplayed()
        val futureDay = today.plusDays(1)
        saveScreenshot("history-calendar-small", dialog = true)
        when {
            futureDay.year != today.year ->
                composeRule.onNodeWithContentDescription("Перейти к следующему месяцу").assertIsNotEnabled()
            futureDay.month != today.month -> {
                composeRule.onNodeWithContentDescription("Перейти к следующему месяцу").performClick()
                composeRule.onNode(calendarDay(futureDay) and hasAnyAncestor(calendar)).assertIsNotEnabled()
                composeRule.onNodeWithContentDescription("Перейти к предыдущему месяцу").performClick()
            }
            else -> composeRule.onNode(calendarDay(futureDay) and hasAnyAncestor(calendar)).assertIsNotEnabled()
        }
        composeRule.onNodeWithContentDescription("Перейти к предыдущему месяцу").performClick()
        val chosen = today.minusMonths(1).withDayOfMonth(15)
        composeRule.onNode(calendarDay(chosen) and hasAnyAncestor(calendar)).performClick()
        composeRule.onNodeWithText("Выбрать").performClick()

        composeRule.onNodeWithText(dateText(chosen)).assertIsDisplayed()
        waitForText("За этот день нет записей")
        composeRule.onNode(calendar).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-night-xhdpi")
    fun longHistoryScrollsToMidnightEntryOnSmallDarkScreen() {
        runBlocking {
            val midnight = at(0, 0)
            water.addMilliliters(40, midnight, midnight)
            repeat(200) { index ->
                val time = midnight + (index + 1) * 60_000L
                water.addMilliliters(10, time, time)
            }
        }
        openHistory()
        waitForText("Выпито: 2040 мл")
        composeRule.onNodeWithText("03:20").assertIsDisplayed()
        saveScreenshot("history-dark-small")
        composeRule.onNodeWithTag("water_history_list").performScrollToIndex(202)
        composeRule.onNodeWithText("00:00").assertIsDisplayed()
        composeRule.onNodeWithText("40 мл").assertIsDisplayed()
    }

    @Test
    fun historicalMutationsUpdateTotalsGoalsAndBothStreaksInTheApp() {
        val yesterday = today.minusDays(1)
        val todayEntryTime = at(0, 0)
        val settings = AppSettingsStore.getInstance(context)
        val goals = database.dailyWaterGoalDao()
        runBlocking {
            goals.upsert(DailyWaterGoalEntity(yesterday.toEpochDay(), 800))
            goals.upsert(DailyWaterGoalEntity(today.toEpochDay(), 1_000))
            goals.ensureProgression(today.toEpochDay())
            water.addMilliliters(1_000, todayEntryTime, todayEntryTime)
            settings.saveWaterSettings(WaterSettings(400, 30))
        }
        waitForText("🏆 Рекорд: 1 день")
        val historyBefore = runBlocking { goals.observeGoalHistoryThrough(today.toEpochDay()).first() }
        val configBefore = runBlocking { goals.getEffectiveConfig(today.toEpochDay()) }
        val todayBefore = runBlocking { water.observeEntries(today.toEpochDay()).first() }
        openYesterday(yesterday)
        composeRule.onNodeWithText("Добавить воду").performClick()
        composeRule.onNodeWithTag("water_input_type_glass").performClick()
        composeRule.onNodeWithTag("water_dialog_quantity").performTextReplacement("2")
        waitForText("Итого: 800 мл")
        composeRule.onNodeWithText("12:00").assertIsDisplayed()
        saveScreenshot("history-add-light", dialog = true)
        composeRule.onNodeWithText("Сохранить").performClick()
        waitForText("Выпито: 800 / 800 мл")
        composeRule.onNodeWithText("Выполнение: 100%").assertIsDisplayed()
        val id = runBlocking { water.observeEntries(yesterday.toEpochDay()).first().single().id }
        openToday()
        waitForText("🔥 Текущая серия: 2 дня")
        waitForText("🏆 Рекорд: 2 дня")

        runBlocking { settings.saveWaterSettings(WaterSettings(450, 30)) }
        openYesterday(yesterday)
        entryAction(id, "Редактировать")
        composeRule.onNodeWithTag("water_dialog_quantity").performTextReplacement("1")
        composeRule.onNodeWithTag("water_history_time").performTextReplacement("00:00")
        waitForText("Итого: 400 мл")
        composeRule.onNodeWithText("Сохранить").performClick()
        waitForText("Выпито: 400 / 800 мл")
        composeRule.onNodeWithText("Выполнение: 50%").assertIsDisplayed()
        composeRule.onNodeWithText("Осталось: 400 мл").assertIsDisplayed()
        composeRule.onNodeWithText("00:00").assertIsDisplayed()
        openToday()
        waitForText("🔥 Текущая серия: 1 день")
        waitForText("🏆 Рекорд: 1 день")

        composeRule.activityRule.scenario.recreate()
        openYesterday(yesterday)
        waitForText("Выпито: 400 / 800 мл")
        entryAction(id, "Удалить")
        waitForText("Удалить эту запись воды?")
        composeRule.onNodeWithText("Отмена").performClick()
        composeRule.onNodeWithText("400 мл").assertIsDisplayed()
        entryAction(id, "Удалить")
        composeRule.onNodeWithText("Удалить").performClick()
        waitForText("За этот день нет записей")
        composeRule.onNodeWithText("Выпито: 0 / 800 мл").assertIsDisplayed()
        composeRule.onNodeWithText("Выполнение: 0%").assertIsDisplayed()
        openToday()
        waitForText("🔥 Текущая серия: 1 день")
        waitForText("🏆 Рекорд: 1 день")
        runBlocking {
            assertEquals(historyBefore, goals.observeGoalHistoryThrough(today.toEpochDay()).first())
            assertEquals(configBefore, goals.getEffectiveConfig(today.toEpochDay()))
            assertEquals(todayBefore, water.observeEntries(today.toEpochDay()).first())
            assertEquals(WaterSettings(450, 30), settings.waterSettings.first())
        }
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h800dp-notnight-xhdpi")
    fun streakRecoversMissingSnapshotOnSmallLightScreen() = checkStreakWithMissingSnapshot()

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h800dp-night-xhdpi")
    fun streakRecoversMissingSnapshotOnSmallDarkScreen() = checkStreakWithMissingSnapshot()

    private fun checkStreakWithMissingSnapshot() {
        val first = today.minusDays(2)
        val missing = today.minusDays(1)
        val goals = database.dailyWaterGoalDao()
        val config = ProgressionConfig(first.toEpochDay(), 500, 250, 1, 2_000)
        val zone = ZoneId.systemDefault()

        fun midnight(day: LocalDate): Long = day.atStartOfDay(zone).toInstant().toEpochMilli()
        suspend fun add(day: LocalDate, ml: Long): Long = water.addMilliliters(ml, midnight(day), midnight(day), zone)
        fun assertStreak(days: String) {
            val current = "🔥 Текущая серия: $days"
            val best = "🏆 Рекорд: $days"
            waitForText(current)
            waitForText(best)
            composeRule.onNodeWithText(current).assertIsDisplayed()
            composeRule.onNodeWithText(best).assertIsDisplayed()
        }

        val id = runBlocking {
            goals.upsert(DailyWaterGoalEntity(first.toEpochDay(), 500))
            goals.upsert(DailyWaterGoalEntity(today.toEpochDay(), 1_000))
            goals.upsertConfig(config.toEntity())
            add(first, 500)
            add(today, 1_000)
            add(missing, 600)
        }
        assertStreak("1 день")
        runBlocking {
            assertEquals(first.toEpochDay(), goals.getEffectiveGoal(missing.toEpochDay())?.effectiveDateEpochDay)
        }

        suspend fun update(day: LocalDate, ml: Long) {
            check(water.updateWaterPortion(id, WaterPortion(WaterInputType.ML, ml, 1, ml), midnight(day), day, zone))
        }

        runBlocking { update(missing, 750) }
        assertStreak("3 дня")
        runBlocking { update(first, 750) }
        assertStreak("1 день")
        runBlocking { update(missing, 900) }
        assertStreak("3 дня")
        runBlocking { check(water.deleteWaterEntry(id)) }
        assertStreak("1 день")
        runBlocking { add(missing, 600) }
        runBlocking { goals.upsertConfig(config.copy(stepMl = 100).toEntity()) }
        assertStreak("3 дня")

        composeRule.activityRule.scenario.recreate()
        assertStreak("3 дня")
        runBlocking {
            assertEquals(first.toEpochDay(), goals.getEffectiveGoal(missing.toEpochDay())?.effectiveDateEpochDay)
            goals.upsert(DailyWaterGoalEntity(missing.toEpochDay(), 700))
        }
        assertStreak("1 день")
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-night-xhdpi")
    fun editorAndDeleteConfirmationWorkOnSmallDarkScreen() {
        val id = runBlocking { water.addMilliliters(250, at(0, 0), at(0, 0)) }
        openHistory()
        waitForText("Выпито: 250 мл")
        entryAction(id, "Редактировать")
        composeRule.onNodeWithText("Редактировать запись воды").assertIsDisplayed()
        composeRule.onNodeWithTag("water_history_time").assertIsDisplayed()
        saveScreenshot("history-edit-dark", dialog = true)
        composeRule.onNodeWithText("Отмена").performClick()
        entryAction(id, "Удалить")
        composeRule.onNodeWithText("Удалить эту запись воды?").assertIsDisplayed()
        saveScreenshot("history-delete-dark", dialog = true)
        composeRule.onNodeWithText("Удалить").performClick()
        waitForText("За этот день нет записей")
    }

    private fun openHistory() = composeRule.onNodeWithTag("bottom_tab_history").performClick()

    private fun openToday() = composeRule.onNodeWithTag("bottom_tab_today").performClick()

    private fun openYesterday(yesterday: LocalDate) {
        openHistory()
        if (composeRule.onAllNodesWithText(dateText(yesterday)).fetchSemanticsNodes().isEmpty()) {
            composeRule.onNodeWithContentDescription("Предыдущий день").performClick()
        }
        waitForText(dateText(yesterday))
        waitForText("Выпито:", substring = true)
    }

    private fun entryAction(id: Long, action: String) {
        composeRule.onNodeWithTag("water_entry_actions_$id").performClick()
        composeRule.onNodeWithText(action).performClick()
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        try {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (timeout: ComposeTimeoutException) {
            throw AssertionError("Не найдено «$text»\n${composeRule.onRoot().printToString()}", timeout)
        }
    }

    private fun calendarDay(date: LocalDate): SemanticsMatcher {
        val datePattern = Regex("(?<!\\d)${Regex.escape(dateText(date))}(?!\\d)")
        return SemanticsMatcher("день ${dateText(date)}") { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty()
                .any { datePattern.containsMatchIn(it.text) }
        }
    }

    private fun dateText(date: LocalDate): String =
        date.format(DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.forLanguageTag("ru-RU")))

    private fun at(hour: Int, minute: Int): Long =
        today.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private suspend fun addPortion(type: WaterInputType, quantity: Long, ml: Int, hour: Int, minute: Int) {
        val time = at(hour, minute)
        water.addWaterPortion(WaterPortion(type, quantity, ml, quantity * ml), time, time)
    }

    private fun saveScreenshot(name: String, dialog: Boolean = false) {
        val outputPath = System.getenv("DAYBALANCE_HISTORY_SCREENSHOTS") ?: return
        val directory = File(outputPath).apply { mkdirs() }
        val file = File(directory, "$name.png")
        val bitmap = composeRule.runOnIdle {
            val activityView = composeRule.activity.window.decorView
            val view = if (dialog) {
                WindowInspector.getGlobalWindowViews().single { it !== activityView && it.isShown }
            } else {
                activityView
            }
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { image ->
                view.draw(Canvas(image))
            }
        }
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
