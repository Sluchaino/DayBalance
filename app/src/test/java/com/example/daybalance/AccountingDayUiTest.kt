package com.example.daybalance

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.preferences.appSettingsDataStore
import com.example.daybalance.data.preferences.saveAccountingDays
import com.example.daybalance.data.repository.FoodRepository
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.domain.model.FoodEventType
import com.example.daybalance.domain.time.AccountingDays
import com.example.daybalance.domain.time.DeviceClock
import com.example.daybalance.domain.time.entryTimeFormat
import com.example.daybalance.domain.water.DEFAULT_GLASS_VOLUME_ML
import com.example.daybalance.ui.history.historyDateFormatter
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.TimeZone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w360dp-h800dp-notnight-xxhdpi")
class AccountingDayUiTest {
    @get:Rule(order = 0)
    val completedSetup = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                resetAppData(context)
                base.evaluate()
            }
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()
    private val context by lazy { ApplicationProvider.getApplicationContext<android.content.Context>() }
    private val store by lazy { AppSettingsStore.getInstance(context) }
    private val database by lazy { AppDatabase.getInstance(context) }
    private val zone = ZoneId.systemDefault()

    @Before
    fun waitForToday() {
        compose.waitUntil(8_000) { compose.onNodeWithContentDescription("Открыть настройки").isDisplayed() }
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h700dp-notnight-xhdpi")
    fun todayKeepsItsTotalAndRetriesAfterScheduleReadFails() {
        waitForText("0 мл")
        compose.onNodeWithText("+ Стакан").performScrollTo().performClick()
        waitForText("$DEFAULT_GLASS_VOLUME_ML мл")
        setStoredTime("broken")
        waitForText("Не удалось загрузить расписание учётных дней.")
        compose.onNodeWithText("$DEFAULT_GLASS_VOLUME_ML мл").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("water_quick_glass").assertIsNotEnabled()
        compose.onNodeWithText("Поел").assertIsNotEnabled()
        compose.onNodeWithTag("accounting_day_retry").assertIsDisplayed()
        setStoredTime("00:00")
        compose.onNodeWithTag("accounting_day_retry").performClick()
        waitForScheduleRecovery()
        compose.onNodeWithTag("water_quick_glass").performScrollTo().assertIsEnabled().performClick()
        waitForText("${DEFAULT_GLASS_VOLUME_ML * 2} мл")
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h700dp-night-xhdpi")
    fun historyKeepsWaterAndFoodAndCanRecoverAfterActivityRecreation() {
        waitForText("0 мл")
        compose.onNodeWithTag("water_quick_glass").performScrollTo().performClick()
        waitForText("$DEFAULT_GLASS_VOLUME_ML мл")
        compose.onNodeWithText("Поел").performScrollTo().performClick()
        val date = withSettings { store.currentAccountingDay(DeviceClock).range.date }
        val water = WaterRepository(database.waterEntryDao())
        val food = FoodRepository(database.foodEventDao())
        compose.onNodeWithTag("bottom_tab_history").performClick()
        waitForText("Выпито: $DEFAULT_GLASS_VOLUME_ML мл")
        val entry = runBlocking { water.observeEntries(date.toEpochDay()).first().single() }
        compose.onNodeWithTag("history_tab_food").performClick()
        compose.waitUntil(8_000) { hasText(" — Поел", substring = true) }
        val event = runBlocking { food.observeEvents(date).first().single() }
        compose.onNodeWithTag("history_tab_water").performClick()

        setStoredTime("broken")
        waitForText("Не удалось загрузить расписание учётных дней.")
        compose.onNodeWithText("Выпито: $DEFAULT_GLASS_VOLUME_ML мл").assertIsDisplayed()
        compose.onNodeWithText("Добавить воду").assertIsNotEnabled()
        compose.onNodeWithTag("water_entry_actions_${entry.id}").performClick()
        compose.onNodeWithText("Редактировать").assertIsNotEnabled()
        compose.onNodeWithText("Удалить").assertIsEnabled().performClick()
        compose.onNodeWithText("Отмена").performClick()

        compose.onNodeWithTag("history_tab_food").performClick()
        compose.onNodeWithText("Добавить событие").assertIsNotEnabled()
        compose.onNodeWithTag("food_event_actions_${event.id}").performClick()
        compose.onNodeWithText("Редактировать").assertIsNotEnabled()
        compose.onNodeWithText("Удалить").assertIsEnabled().performClick()
        compose.onNodeWithText("Отмена").performClick()
        compose.activityRule.scenario.recreate()
        waitForText("Не удалось загрузить расписание учётных дней.")
        compose.onNodeWithTag("accounting_day_retry").assertIsDisplayed()
        compose.onNodeWithText("Добавить событие").assertIsNotEnabled()

        compose.onNodeWithTag("accounting_day_retry").performClick()
        waitForText("Не удалось загрузить расписание учётных дней.")
        setStoredTime("00:00")
        compose.onNodeWithTag("accounting_day_retry").performClick()
        waitForScheduleRecovery()
        compose.onNodeWithText("Добавить событие").assertIsEnabled()
        compose.onNodeWithTag("history_tab_water").performClick()
        waitForText("Выпито: $DEFAULT_GLASS_VOLUME_ML мл")
        compose.onNodeWithText("Добавить воду").assertIsEnabled()
        assertEquals(listOf(entry), runBlocking { water.observeEntries(date.toEpochDay()).first() })
        assertEquals(listOf(event), runBlocking { food.observeEvents(date).first() })
    }

    private fun setStoredTime(value: String) = withSettings {
        context.appSettingsDataStore.edit { it[stringPreferencesKey("dayStartTime")] = value }
    }

    private fun waitForScheduleRecovery() = compose.waitUntil(8_000) {
        !hasText("Не удалось загрузить расписание учётных дней.") &&
            !hasText("Загрузка расписания учётных дней…")
    }

    @Test
    fun settingsOpensTheMaterialClockAndShowsDefaultTransition() {
        openSettings()
        compose.onNodeWithText("Начало учётного дня: 00:00").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Следующий переход:", substring = true).assertIsDisplayed()
        screenshot("settings-midnight-light")
        compose.onNodeWithText("Начало учётного дня: 00:00").performClick()
        compose.onNodeWithText("Начало учётного дня").assertIsDisplayed()
        screenshot("time-picker-light", dialog = true)
        compose.onNodeWithText("Отмена").performClick()
        compose.onNodeWithText("Начало учётного дня: 00:00").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h700dp-night-xhdpi")
    fun savingFourAmShowsPendingTransitionAndExample() {
        openSettings()
        compose.onNodeWithText("Начало учётного дня: 00:00").performScrollTo().performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("04")
        compose.onNodeWithText("Сохранить").performClick()
        waitForText("Начало учётного дня: 04:00")
        compose.onNodeWithText("Следующий переход:", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Вторник, 02:00 — понедельник.", substring = true).performScrollTo().assertIsDisplayed()
        val now = Instant.now()
        val schedule = withSettings { store.accountingDays(now, zone) }
        assertEquals(LocalTime.of(4, 0), schedule.dayStartTime)
        assertEquals(LocalDate.now(zone), schedule.dayAt(now, zone).range.date)
        screenshot("settings-four-am-dark")
    }

    @Test
    fun backdatedWaterAndFoodKeepTheChosenAccountingDateInHistoryAndStatistics() {
        val today = LocalDate.now(zone)
        val selected = today.minusDays(2)
        val setup = today.minusDays(5).atTime(12, 0).atZone(zone).toInstant()
        val water = WaterRepository(database.waterEntryDao())
        val food = FoodRepository(database.foodEventDao())
        seedSchedule(setup)
        compose.onNodeWithTag("bottom_tab_history").performClick()
        compose.onNodeWithTag("history_tab_water").performClick()
        selectPastDate(selected, "Выпито: 0 мл")

        compose.onNodeWithText("Добавить воду").performClick()
        compose.onNodeWithTag("water_dialog_quantity").performTextReplacement("350")
        compose.onNodeWithTag("water_history_time").performTextReplacement("02:00")
        compose.onNodeWithText("Сохранить").performClick()
        waitForText("Выпито: 350 мл")
        val waterEntry = runBlocking { water.observeEntries(selected.toEpochDay()).first().single() }
        assertEquals(selected.plusDays(1).atTime(2, 0).atZone(zone).toInstant().toEpochMilli(), waterEntry.occurredAt)
        compose.onNodeWithTag("water_entry_actions_${waterEntry.id}").performClick()
        compose.onNodeWithText("Редактировать").performClick()
        compose.onNodeWithTag("water_history_time").performTextReplacement("03:00")
        compose.onNodeWithText("Сохранить").performClick()
        waitForText("03:00")
        val editedWater = runBlocking { water.observeEntries(selected.toEpochDay()).first().single() }
        val editedAt = selected.plusDays(1).atTime(3, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(editedAt, editedWater.occurredAt)

        compose.onNodeWithTag("history_tab_food").performClick()
        selectPastDate(selected, "За этот день событий пока нет")
        compose.onNodeWithText("Добавить событие").performClick()
        compose.onNodeWithTag("food_history_time").performTextReplacement("02:00")
        compose.onNodeWithText("Сохранить").performClick()
        waitForText("02:00 — Поел")
        val foodEntry = runBlocking { food.observeEvents(selected).first().single() }
        assertEquals(waterEntry.occurredAt, foodEntry.occurredAt)
        compose.onNodeWithTag("food_event_actions_${foodEntry.id}").performClick()
        compose.onNodeWithText("Редактировать").performClick()
        compose.onNodeWithTag("food_history_time").performTextReplacement("03:00")
        compose.onNodeWithText("Сохранить").performClick()
        waitForText("03:00 — Поел")
        assertEquals(editedAt, runBlocking { food.observeEvents(selected).first().single().occurredAt })

        compose.onNodeWithText("Статистика").performClick()
        waitForText("Всего событий: 1")
        compose.onNodeWithTag("statistics_food_chart_$selected").performClick()
        waitForText("03:00 — Поел")
        compose.onNodeWithText(historyDateFormatter.format(selected)).assertIsDisplayed()
    }

    @Test
    fun todayQuickActionsWriteToTheActiveAccountingDate() {
        val localNow = ZonedDateTime.now(zone)
        val accountingStart = LocalTime.of(4, 0)
        val setupHour = if (localNow.toLocalTime() < accountingStart) 12 else 1
        val setup = localNow.toLocalDate().minusDays(5).atTime(setupHour, 0).atZone(zone).toInstant()
        seedSchedule(setup)
        val today = withSettings {
            store.accountingDays(localNow.toInstant(), zone).dayAt(localNow.toInstant(), zone).range.date
        }
        check(today != localNow.toLocalDate())
        val water = WaterRepository(database.waterEntryDao())
        val food = FoodRepository(database.foodEventDao())
        compose.waitUntil(8_000) {
            compose.onAllNodesWithTag("water_quick_glass").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("water_quick_glass").performScrollTo().performClick()
        waitForText("$DEFAULT_GLASS_VOLUME_ML мл")
        compose.onNodeWithText("Поел").performScrollTo().performClick()
        compose.waitUntil(8_000) { hasText("— Поел", substring = true) }
        compose.onNodeWithText("Перекус").performScrollTo().performClick()
        compose.waitUntil(8_000) { hasText("— Перекус", substring = true) }
        assertEquals(1, runBlocking { water.observeEntries(today.toEpochDay()).first().size })
        val events = runBlocking { food.observeEvents(today).first() }
        assertEquals(setOf(FoodEventType.MAIN, FoodEventType.SNACK), events.map { it.eventType }.toSet())
        assertEquals(zone.id, events.first().zoneId)
        assertEquals(today.toEpochDay(), events.first().accountingEpochDay)
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h700dp-notnight-xhdpi")
    fun movesWaterAndFoodToAnotherPeriodInLightTheme() = verifyHistoryMoves("light")

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h700dp-night-xhdpi")
    fun movesWaterAndFoodToAnotherPeriodInDarkTheme() = verifyHistoryMoves("dark")

    private fun verifyHistoryMoves(theme: String) {
        val date = LocalDate.now(zone).minusDays(2)
        seedSchedule(date.minusDays(3).atTime(12, 0).atZone(zone).toInstant())
        val water = WaterRepository(database.waterEntryDao())
        val food = FoodRepository(database.foodEventDao())
        val at = date.atTime(15, 0).atZone(zone).toInstant().toEpochMilli()
        val waterId = runBlocking { water.addMilliliters(350, at, at, zone) }
        val foodId = runBlocking { food.addEvent(FoodEventType.MAIN, at, at, zone) }

        compose.onNodeWithTag("bottom_tab_history").performClick()
        compose.onNodeWithTag("history_tab_water").performClick()
        selectPastDate(date, "Выпито: 350 мл")
        compose.onNodeWithTag("water_entry_actions_$waterId").performClick()
        compose.onNodeWithText("Редактировать").performClick()
        compose.onNodeWithTag("water_entry_calendar-previous-day").performScrollTo().performClick()
        compose.onNodeWithTag("water_history_time").performScrollTo().performTextReplacement("02:00")
        screenshot("move-water-$theme", dialog = true)
        compose.onNodeWithText("Сохранить").performClick()
        waitForText("Выпито: 0 мл")
        compose.onNodeWithContentDescription("Предыдущий день").performClick()
        waitForText("Выпито: 350 мл")
        val movedWater = runBlocking { water.observeEntries(date.minusDays(1).toEpochDay()).first().single() }
        assertEquals(waterId, movedWater.id)
        assertEquals(at, movedWater.createdAt)

        compose.onNodeWithTag("history_tab_food").performClick()
        selectPastDate(date, "15:00 — Поел")
        compose.onNodeWithTag("food_event_actions_$foodId").performClick()
        compose.onNodeWithText("Редактировать").performClick()
        compose.onNodeWithTag("food_entry_calendar-previous-day").performScrollTo().performClick()
        compose.onNodeWithTag("food_history_time").performScrollTo().performTextReplacement("02:00")
        screenshot("move-food-$theme", dialog = true)
        compose.onNodeWithText("Сохранить").performClick()
        waitForText("За этот день событий пока нет")
        compose.onNodeWithContentDescription("Предыдущий день").performClick()
        waitForText("02:00 — Поел")
        val movedFood = runBlocking { food.observeEvents(date.minusDays(1)).first().single() }
        assertEquals(foodId, movedFood.id)
        assertEquals(at, movedFood.createdAt)
        assertEquals(date.atTime(2, 0).atZone(zone).toInstant().toEpochMilli(), movedFood.occurredAt)
        assertEquals(movedFood.occurredAt, movedWater.occurredAt)
        assertEquals(zone.id, movedFood.zoneId)
        assertEquals(zone.id, movedWater.zoneId)
        runBlocking {
            assertEquals(350L, water.observeDailyTotals(date.minusDays(1).toEpochDay()..date.toEpochDay()).first().single().totalMl)
            assertEquals(1, food.observeDailyCounts(date.minusDays(1).toEpochDay()..date.toEpochDay()).first().size)
        }
    }

    @Test
    fun timeZoneBroadcastKeepsQuickActionsAndOpenHistoryOnTheSameDate() {
        val originalZone = TimeZone.getDefault()
        val away = if (zone == ZoneId.of("Pacific/Auckland")) "America/Los_Angeles" else "Pacific/Auckland"
        val water = WaterRepository(database.waterEntryDao())
        val food = FoodRepository(database.foodEventDao())
        val now = Instant.now()
        val today = withSettings { store.accountingDays(now, zone).dayAt(now, zone).range.date }
        try {
            compose.onNodeWithTag("bottom_tab_history").performClick()
            compose.onNodeWithTag("history_tab_water").performClick()
            waitForText("Выпито: 0 мл")
            compose.onNodeWithText("Добавить воду").performClick()
            changeSystemZone(TimeZone.getTimeZone(away))
            compose.onNodeWithTag("water_dialog_quantity").performTextReplacement("125")
            compose.onNodeWithText("Сохранить").performClick()
            waitForText("Выпито: 125 мл")

            compose.onNodeWithTag("bottom_tab_today").performClick()
            compose.onNodeWithTag("water_quick_glass").performScrollTo().performClick()
            compose.onNodeWithTag("water_quick_sip").performScrollTo().performClick()
            compose.onNodeWithText("Поел").performScrollTo().performClick()
            compose.waitUntil(8_000) { hasText("— Поел", substring = true) }
            compose.onNodeWithText("Перекус").performScrollTo().performClick()
            compose.waitUntil(8_000) { hasText("— Перекус", substring = true) }
            val quickFood = runBlocking { food.observeEvents(today).first() }
            assertEquals(2, quickFood.size)
            assertEquals(setOf(zone.id), quickFood.map { it.zoneId }.toSet())
            val foodTime = Instant.ofEpochMilli(quickFood.first().occurredAt).truncatedTo(ChronoUnit.MINUTES)

            compose.onNodeWithTag("bottom_tab_history").performClick()
            compose.onNodeWithTag("history_tab_food").performClick()
            waitForText(historyDateFormatter.format(today))
            waitForText("Добавить событие")
            compose.onNodeWithText("Добавить событие").performClick()
            compose.onNodeWithTag("food_history_time").performTextReplacement(entryTimeFormat.format(foodTime.atZone(zone)))
            changeSystemZone(originalZone)
            compose.onNodeWithText("Сохранить").performClick()
            compose.waitUntil(8_000) {
                compose.onAllNodesWithText("— Поел", substring = true).fetchSemanticsNodes().size == 2
            }
            runBlocking {
                val addedFood = food.observeEvents(today).first().single { row -> quickFood.none { it.id == row.id } }
                assertEquals(foodTime.toEpochMilli(), addedFood.occurredAt)
                assertEquals(zone.id, addedFood.zoneId)
                val savedWater = water.observeEntries(today.toEpochDay()).first()
                assertEquals(3, savedWater.size)
                assertEquals(setOf(zone.id), savedWater.map { it.zoneId }.toSet())
            }
        } finally {
            changeSystemZone(originalZone)
        }
    }

    private fun changeSystemZone(timeZone: TimeZone) {
        TimeZone.setDefault(timeZone)
        val intent = Intent(Intent.ACTION_TIMEZONE_CHANGED).putExtra("time-zone", timeZone.id)
        context.sendBroadcast(intent)
        compose.waitForIdle()
    }

    private fun seedSchedule(setup: Instant) = withSettings {
        context.appSettingsDataStore.edit { prefs ->
            prefs.saveAccountingDays(AccountingDays().changeTime(setup, LocalTime.of(4, 0), zone))
        }
    }

    private fun <T> withSettings(operation: suspend () -> T): T {
        val update = CoroutineScope(Dispatchers.IO).async { operation() }
        return try {
            compose.waitUntil(8_000) { update.isCompleted }
            runBlocking { update.await() }
        } finally {
            update.cancel()
        }
    }

    private fun selectPastDate(date: LocalDate, emptyText: String) {
        val now = Instant.now()
        val today = withSettings { store.accountingDays(now, zone).dayAt(now, zone).range.date }
        waitForText(historyDateFormatter.format(today))
        repeat((today.toEpochDay() - date.toEpochDay()).toInt()) {
            compose.onNodeWithContentDescription("Предыдущий день").performClick()
        }
        waitForText(historyDateFormatter.format(date))
        waitForText(emptyText)
    }

    private fun openSettings() {
        compose.onNodeWithContentDescription("Открыть настройки").performClick()
        waitForText("Начало учётного дня: 00:00")
    }

    private fun hasText(text: String, substring: Boolean = false): Boolean =
        compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

    private fun waitForText(text: String) = compose.waitUntil(8_000) { hasText(text) }

    private fun screenshot(name: String, dialog: Boolean = false) {
        val path = System.getenv("DAYBALANCE_ACCOUNTING_DAY_SCREENSHOTS") ?: return
        val directory = File(path).apply { mkdirs() }
        val bitmap = compose.runOnIdle {
            val activityView = compose.activity.window.decorView
            val view = if (dialog) {
                WindowInspector.getGlobalWindowViews().single { it !== activityView && it.isShown }
            } else activityView
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        File(directory, "$name.png").outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
    }
}
