package com.example.daybalance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.local.entity.DailyWaterGoalEntity
import com.example.daybalance.data.local.entity.WaterSettingsEntity
import com.example.daybalance.data.local.entity.WaterEntryEntity
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.preferences.appSettingsDataStore
import com.example.daybalance.data.preferences.saveAccountingDays
import com.example.daybalance.data.repository.FoodRepository
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.domain.model.FoodEventType
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.time.AccountingDays
import com.example.daybalance.domain.time.DeviceClock
import com.example.daybalance.domain.time.DeviceTimeChanges
import com.example.daybalance.domain.water.WaterPortion
import com.example.daybalance.domain.water.WaterTrackingMode
import com.example.daybalance.ui.history.historyDateFormatter
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h780dp-notnight-xhdpi")
class HistoryStatisticsUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val context by lazy { ApplicationProvider.getApplicationContext<Context>() }
    private val database by lazy { AppDatabase.getInstance(context) }
    private val water by lazy { WaterRepository(database.waterEntryDao()) }
    private val food by lazy { FoodRepository(database.foodEventDao()) }

    @Before
    fun resetState() {
        resetAppData(context)
        waitForText("0 мл")
    }

    @Test
    fun waterChartUsesRoomGoalsAndDaySelectionShowsTheMatchingRecords() {
        val today = LocalDate.now()
        val recorded = today.minusDays(2)
        val gap = today.minusDays(1)
        val old = today.minusDays(35)
        val goals = database.dailyWaterGoalDao()
        val entry = runBlocking {
            goals.upsert(DailyWaterGoalEntity(recorded.toEpochDay(), 500))
            goals.upsert(DailyWaterGoalEntity(gap.toEpochDay(), 700))
            goals.upsert(DailyWaterGoalEntity(today.toEpochDay(), 800))
            addWater(today, 900)
            addWater(recorded, 200)
            addWater(recorded.minusDays(1), 100)
            addWater(old, 50)
            addWater(recorded, 400)
        }
        openStatistics("water")
        waitForText("Всего выпито: 1600 мл")
        compose.onNodeWithText("7 дней").assertIsSelected()
        waitForText("Выполненные цели: 1 из 2 дней")
        waitForText("Сегодня цель выполнена: 900 из 800 мл")
        compose.onNodeWithTag("statistics_water_chart_$gap").assertContentDescriptionContains(
            "Нет записей воды", substring = true,
        )
        compose.onNodeWithTag("statistics_water_chart_$today").assertContentDescriptionContains(
            "День ещё не завершён", substring = true,
        )
        screenshot("water-statistics-light")
        compose.onNodeWithTag("history_statistics_list").performScrollToIndex(2)
        compose.onNodeWithText("Выполнение: 50%").assertIsDisplayed()
        screenshot("water-summary-light")
        compose.onNodeWithTag("history_statistics_list").performScrollToIndex(0)

        for (period in listOf("30 дней", "90 дней", "Всё время")) {
            compose.onNodeWithText(period).performClick().assertIsSelected()
        }
        waitForText("Всего выпито: 1650 мл")
        compose.onNodeWithTag("statistics_water_chart").performScrollToIndex(35)
        compose.onNodeWithTag("statistics_water_chart_$old").assertIsDisplayed().performClick()
        waitForText(historyDateFormatter.format(old))
        waitForText("Выпито: 50 мл")

        compose.onNodeWithText("Статистика").performClick()
        compose.onNodeWithText("7 дней").performClick()
        waitForText("Всего выпито: 1600 мл")
        runBlocking {
            water.updateWaterPortion(entry, WaterPortion(WaterInputType.ML, 800, 1, 800), at(recorded))
        }
        waitForText("Всего выпито: 2000 мл")
        runBlocking { goals.upsert(DailyWaterGoalEntity(recorded.toEpochDay(), 1_100)) }
        waitForText("Выполненные цели: 0 из 2 дней")
        runBlocking { water.deleteWaterEntry(entry) }
        waitForText("Всего выпито: 1200 мл")
        compose.onNodeWithTag("statistics_water_chart_$gap").performClick()
        waitForText("Дневная цель: 700 мл")
        waitForText("За этот день нет записей")
        compose.onNodeWithText("Добавить воду").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h780dp-night-xhdpi")
    fun foodChartShowsBothSeriesEmptyDaysAndLiveEditsInDarkTheme() {
        val today = LocalDate.now()
        val date = today.minusDays(2)
        val old = today.minusDays(75)
        val gap = today.minusDays(1)
        val id = runBlocking {
            addFood(date, FoodEventType.MAIN)
            addFood(date, FoodEventType.MAIN)
            addFood(old, FoodEventType.MAIN)
            addFood(date, FoodEventType.SNACK)
        }
        openStatistics("food")
        waitForText("Всего событий: 3")
        waitForText("Поел: 2")
        waitForText("Перекус: 1")
        screenshot("food-statistics-dark")

        compose.onNodeWithText("30 дней").performClick()
        waitForText("Всего событий: 3")
        compose.onNodeWithText("90 дней").performClick()
        waitForText("Всего событий: 4")
        compose.onNodeWithText("Всё время").performClick()
        waitForText("Всего событий: 4")
        compose.onNodeWithTag("statistics_food_chart").performScrollToIndex(75)
        compose.onNodeWithTag("statistics_food_chart_$old").assertIsDisplayed()
        compose.onNodeWithTag("statistics_food_chart").performScrollToIndex(0)
        compose.onNodeWithTag("statistics_food_chart_$gap")
            .assertContentDescriptionContains("Поел: 0. Перекус: 0.", substring = true)
            .performClick()
        waitForText(historyDateFormatter.format(gap))
        waitForText("Перекус: 0")
        waitForText("За этот день событий пока нет")
        compose.onNodeWithText("Добавить событие").assertIsDisplayed()
        screenshot("food-day-from-chart-dark")

        compose.onNodeWithText("Статистика").performClick()
        waitForText("Всего событий: 4")
        runBlocking { food.updateEvent(id, FoodEventType.MAIN, at(date)) }
        waitForText("Поел: 4")
        runBlocking { food.deleteEvent(id) }
        waitForText("Всего событий: 3")
        runBlocking { addFood(today, FoodEventType.SNACK) }
        waitForText("Всего событий: 4")
        compose.onNodeWithTag("statistics_food_chart_$date").performClick()
        waitForText("Поел: 2")
        waitForText("Перекус: 0")
    }

    @Test
    fun emptyPeriodsAndObservationShowWhatDataIsMissing() {
        val today = LocalDate.now()
        runBlocking {
            database.dailyWaterGoalDao().upsertSettings(WaterSettingsEntity(mode = WaterTrackingMode.OBSERVATION.name))
            addFood(today.minusDays(10), FoodEventType.MAIN)
        }
        openStatistics("water")
        waitForText("За этот период нет записей воды и дневных целей.")
        waitForText("Нет завершённых дней с целью для расчёта выполнения.")
        runBlocking { addWater(today.minusDays(1), 350) }
        waitForText("Всего выпито: 350 мл")
        waitForText("Нет завершённых дней с целью для расчёта выполнения.")

        compose.onNodeWithTag("history_tab_food").performClick()
        compose.onNodeWithText("Статистика").performClick()
        waitForText("За этот период нет записей питания.")
        screenshot("food-empty-light")
        compose.onNodeWithText("30 дней").performClick()
        waitForText("Всего событий: 1")
    }

    @Test
    fun localDateChangeKeepsTodayMarkerUntilTheAccountingBoundary() {
        val originalZone = TimeZone.getDefault()
        try {
            changeZone("Pacific/Honolulu")
            val oldToday = LocalDate.now()
            val oldZone = ZoneId.of("Pacific/Honolulu")
            runBlocking {
                context.appSettingsDataStore.edit { prefs ->
                    prefs.saveAccountingDays(AccountingDays().reconcile(DeviceClock.instant(), oldZone))
                }
            }
            // This instant is already on the next date in Kiritimati.
            runBlocking { addFood(oldToday, FoodEventType.SNACK, ZoneId.of("Pacific/Honolulu"), hour = 23) }
            openStatistics("food")
            waitForText("Всего событий: 1")
            compose.onNodeWithTag("statistics_food_chart_$oldToday")
                .assertContentDescriptionContains("День ещё не завершён", substring = true)

            changeZone("Pacific/Kiritimati")
            val newToday = oldToday.plusDays(1)
            assertEquals(newToday, LocalDate.now())
            val state = runBlocking { AppSettingsStore.getInstance(context).currentAccountingDay(DeviceClock) }
            assertEquals(oldToday, state.range.date)
            compose.onNodeWithTag("statistics_food_chart_$newToday").assertDoesNotExist()
            compose.onNodeWithTag("statistics_food_chart_$oldToday")
                .assertContentDescriptionContains("День ещё не завершён", substring = true)
                .assertContentDescriptionContains("Перекус: 1", substring = true).performClick()
            waitForText(historyDateFormatter.format(oldToday))
            waitForText("Перекус: 1")
        } finally {
            TimeZone.setDefault(originalZone)
            DeviceTimeChanges.invalidate()
        }
    }

    @Test
    fun failedAggregateCanBeRetriedAfterTheDataBecomesReadable() {
        val yesterday = LocalDate.now().minusDays(1)
        val dao = database.waterEntryDao()
        val invalid = runBlocking {
            addWater(yesterday, 350)
            // Force SQLite integer overflow in SUM without changing the database schema.
            dao.insert(
                WaterEntryEntity(
                    inputType = WaterInputType.ML,
                    quantity = Long.MAX_VALUE,
                    unitVolumeMl = 1,
                    totalVolumeMl = Long.MAX_VALUE,
                    occurredAt = at(yesterday),
                    createdAt = at(yesterday),
                    accountingEpochDay = yesterday.toEpochDay(),
                    zoneId = ZoneId.systemDefault().id,
                ),
            )
        }
        openStatistics("water")
        waitForText("Не удалось загрузить статистику.")
        runBlocking { dao.deleteById(invalid) }
        compose.onNodeWithText("Повторить").performClick()
        waitForText("Всего выпито: 350 мл")
    }

    private fun changeZone(zone: String) {
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
        DeviceTimeChanges.invalidate()
    }

    private fun openStatistics(category: String) {
        compose.onNodeWithTag("bottom_tab_history").performClick()
        compose.onNodeWithTag("history_tab_$category").performClick()
        compose.onNodeWithText("Статистика").performClick()
    }

    private fun waitForText(text: String) {
        compose.waitUntil(8_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun at(date: LocalDate, zone: ZoneId = ZoneId.systemDefault(), hour: Int = 0): Long =
        date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private suspend fun addWater(date: LocalDate, ml: Long): Long =
        water.addMilliliters(ml, at(date), at(date))

    private suspend fun addFood(
        date: LocalDate,
        type: FoodEventType,
        zone: ZoneId = ZoneId.systemDefault(),
        hour: Int = 0,
    ): Long = food.addEvent(type, at(date, zone, hour), at(date, zone, hour), zone)

    private fun screenshot(name: String) {
        val path = System.getenv("DAYBALANCE_STATISTICS_SCREENSHOTS") ?: return
        val directory = File(path).apply { mkdirs() }
        val bitmap = compose.runOnIdle {
            val view = compose.activity.window.decorView
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        File(directory, "$name.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }
}
