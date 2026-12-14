package com.example.daybalance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.repository.WeightRepository
import com.example.daybalance.ui.history.historyDateFormatter
import java.io.File
import java.time.Instant
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters.previousOrSame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h568dp-notnight-xhdpi")
class WeightUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val context by lazy { ApplicationProvider.getApplicationContext<Context>() }
    private val database by lazy { AppDatabase.getInstance(context) }
    private val repository by lazy { WeightRepository(database.weightEntryDao()) }
    private val today = LocalDate.now()

    @Before
    fun reset() {
        resetAppData(context)
        waitForText("0 мл")
    }

    @Test
    fun todayShowsEmptyCardAddsWeightAndEditsTheSameMeasurement() {
        waitForText("Вес ещё не записан")
        compose.onNodeWithTag("weight_card").performScrollTo()
        compose.onNodeWithText("Вес ещё не записан").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Записать вес").assertIsDisplayed()
        screenshot("weight-empty-light")
        compose.onNodeWithText("Записать вес").performScrollTo().performClick()
        compose.onNodeWithTag("weight_input").assertIsDisplayed()
        screenshot("weight-add-light", dialog = true)
        compose.onNodeWithText("Сохранить").performClick()
        waitForText("Введите от 0,1 до 1000 кг с точностью до одной десятой.")
        assertNull(runBlocking { repository.observeEntry(today).first() })

        save("78")
        waitForText("78,0 кг")
        compose.onNodeWithText(historyDateFormatter.format(today)).performScrollTo().assertIsDisplayed()
        val first = checkNotNull(runBlocking { repository.observeEntry(today).first() })
        compose.onNodeWithText("Изменить вес").performScrollTo().performClick()
        compose.onNodeWithTag("weight_input").assertTextContains("78,0")
        save("78.5")
        waitForText("78,5 кг")
        assertEquals(first.copy(weightGrams = 78_500), runBlocking { repository.observeEntry(today).first() })
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-night-xhdpi")
    fun historyAddsAndEditsPastMeasurementAndRefreshesTodayAfterDelete() {
        val yesterday = today.minusDays(1)
        runBlocking { repository.save(today, 78_500, Instant.now()) }
        openWeightHistory()
        waitForText("78,5 кг")
        previousDay()
        waitForText("За этот день вес не записан")
        compose.onNodeWithText("Записать вес").performClick()
        save("79,1")
        waitForText("79,1 кг")
        assertEquals(79_100, runBlocking { repository.observeEntry(yesterday).first()?.weightGrams })
        screenshot("weight-history-dark")
        compose.onNodeWithText("Изменить вес").performClick()
        compose.onNodeWithTag("weight_input").assertTextContains("79,1")
        screenshot("weight-edit-dark", dialog = true)
        save("78,2")
        waitForText("78,2 кг")
        openToday()
        waitForText("К предыдущему: +0,3 кг")
        compose.onNodeWithTag("weight_card").performScrollTo()
        compose.onNodeWithText("К предыдущему: +0,3 кг").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Изменить вес").assertIsDisplayed()
        screenshot("weight-today-dark")

        openWeightHistory()
        waitForText("78,5 кг")
        compose.onNodeWithText("Удалить").performClick()
        screenshot("weight-delete-dark", dialog = true)
        compose.onNodeWithText("Отмена").performClick()
        assertNotNull(runBlocking { repository.observeEntry(today).first() })
        deleteMeasurement()
        waitForText("За этот день вес не записан")
        openToday()
        waitForText("78,2 кг")
        compose.onNodeWithText("К предыдущему: +0,3 кг").assertDoesNotExist()
        compose.onNodeWithText("Записать вес").performScrollTo().assertIsDisplayed()

        openWeightHistory()
        waitForText("За этот день вес не записан")
        previousDay()
        waitForText("78,2 кг")
        deleteMeasurement()
        waitForText("За этот день вес не записан")
        openToday()
        waitForText("Вес ещё не записан")
    }

    @Test
    fun calendarDoesNotAllowTomorrowAndCanSelectAnEarlierDate() {
        openWeightHistory()
        waitForText("За этот день вес не записан")
        compose.onNodeWithContentDescription("Следующий день").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Выбрать дату", substring = true).performClick()
        val calendar = hasTestTag("weight_history_calendar")
        compose.onNode(calendar).assertIsDisplayed()
        val tomorrow = today.plusDays(1)
        when {
            tomorrow.year != today.year ->
                compose.onNodeWithContentDescription("Перейти к следующему месяцу").assertIsNotEnabled()
            tomorrow.month != today.month -> {
                compose.onNodeWithContentDescription("Перейти к следующему месяцу").performClick()
                compose.onNode(calendarDay(tomorrow) and hasAnyAncestor(calendar)).assertIsNotEnabled()
                compose.onNodeWithContentDescription("Перейти к предыдущему месяцу").performClick()
            }
            else -> compose.onNode(calendarDay(tomorrow) and hasAnyAncestor(calendar)).assertIsNotEnabled()
        }
        screenshot("weight-calendar-light", dialog = true)
        compose.onNodeWithContentDescription("Перейти к предыдущему месяцу").performClick()
        val chosen = today.minusMonths(1).withDayOfMonth(15)
        compose.onNode(calendarDay(chosen) and hasAnyAncestor(calendar)).performClick()
        compose.onNodeWithText("Выбрать").performClick()
        compose.onNodeWithText(historyDateFormatter.format(chosen)).assertIsDisplayed()
        waitForText("За этот день вес не записан")
        compose.onNodeWithText("Записать вес").performClick()
        save("0,1")
        waitForText("0,1 кг")
        assertEquals(100, runBlocking { repository.observeEntry(chosen).first()?.weightGrams })
    }

    @Test
    fun movingBetweenWeeksUpdatesSelectedDayStatisticsAndChartAt320Dp() {
        val sunday = today.with(previousOrSame(DayOfWeek.MONDAY)).minusDays(1)
        val destination = sunday.minusDays(1)
        val original = runBlocking {
            repository.save(today, 80_000, Instant.EPOCH)
            repository.save(sunday, 76_000, Instant.EPOCH)
            checkNotNull(repository.observeEntry(today).first())
        }
        openWeightHistory()
        waitForText("80,0 кг")
        compose.onNodeWithText("Изменить вес").performClick()
        compose.onNodeWithText("Дата измерения").assertIsDisplayed()
        compose.onNodeWithTag("weight_edit_date").assertTextContains(historyDateFormatter.format(today))
        compose.onNodeWithTag("weight_input").assertIsDisplayed()
        compose.onNodeWithTag("weight_dialog_confirm").assertIsDisplayed()
        chooseMeasurementDate(today, destination)
        compose.onNodeWithTag("weight_input").assertIsNotEnabled().assertTextContains("80,0")
        compose.onNodeWithTag("weight_dialog_confirm").performClick()
        waitForText("80,0 кг")
        compose.onNodeWithText(historyDateFormatter.format(destination)).assertIsDisplayed()
        assertEquals(original.copy(measurementDate = destination), runBlocking {
            repository.observeEntry(destination).first()
        })

        scrollWeightHistory("weekly-statistics")
        waitForText("Измерений на этой неделе: 0")
        compose.onNodeWithText("Измерений на прошлой неделе: 2").assertIsDisplayed()
        compose.onNodeWithText("Среднее за прошлую неделю: 78,0 кг").assertIsDisplayed()
        compose.onNodeWithText("Для сравнения нужны измерения за обе недели.").assertIsDisplayed()
        scrollWeightHistory("chart")
        chooseWeightPeriod("Всё время")
        scrollWeightHistory("weight-plot")
        compose.onNodeWithTag("weight_chart_plot").performTouchInput {
            click(Offset(width * 0.03f, height * 0.06f))
        }
        compose.onNodeWithTag("weight_chart_selected")
            .assertTextContains("${historyDateFormatter.format(destination)} · 80,0 кг")
        scrollWeightHistory(original.id)
        compose.onNodeWithTag("weight_measurement_$destination").assertIsDisplayed()
        compose.onNodeWithTag("weight_measurement_$today").assertDoesNotExist()

        compose.onNodeWithContentDescription("Выбрать дату", substring = true).performClick()
        chooseCalendarDay("weight_history_calendar", destination, today)
        scrollWeightHistory("selected-day")
        waitForText("За этот день вес не записан")
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-night-xhdpi")
    fun occupiedDateLeavesEditOpenAndAllowsRetryAt320DpInDarkTheme() {
        val occupied = today.minusDays(1)
        val destination = today.minusDays(2)
        val before = runBlocking {
            repository.save(today, 80_000, Instant.EPOCH)
            repository.save(occupied, 76_000, Instant.EPOCH)
            repository.observeHistory().first()
        }
        openWeightHistory()
        waitForText("80,0 кг")
        compose.onNodeWithText("Изменить вес").performClick()
        chooseMeasurementDate(today, occupied)
        compose.onNodeWithTag("weight_dialog_confirm").performClick()
        waitForText("На эту дату уже есть измерение веса")
        compose.onNodeWithText("На эту дату уже есть измерение веса").assertIsDisplayed()
        compose.onNodeWithTag("weight_edit_date").assertTextContains(historyDateFormatter.format(occupied))
        compose.onNodeWithTag("weight_dialog_confirm").assertIsDisplayed()
        assertEquals(before, runBlocking { repository.observeHistory().first() })

        chooseMeasurementDate(occupied, destination)
        compose.onNodeWithText("На эту дату уже есть измерение веса").assertDoesNotExist()
        compose.onNodeWithTag("weight_dialog_confirm").performClick()
        waitForText("80,0 кг")
        compose.onNodeWithText(historyDateFormatter.format(destination)).assertIsDisplayed()
        assertEquals(listOf(before.last().copy(measurementDate = destination), before.first()), runBlocking {
            repository.observeHistory().first()
        })
    }

    @Test
    fun sqliteFailureKeepsTheFormAndRetryPersistsTheValue() {
        openWeightHistory()
        waitForText("За этот день вес не записан")
        compose.onNodeWithText("Записать вес").performClick()
        sql(
            "CREATE TRIGGER fail_weight_insert BEFORE INSERT ON weight_entries " +
                "BEGIN SELECT RAISE(ABORT, 'test insert failure'); END",
        )
        try {
            save("1000")
            waitForText("Не удалось сохранить вес. Попробуйте ещё раз.")
            compose.onNodeWithTag("weight_input").assertTextContains("1000")
            assertNull(runBlocking { repository.observeEntry(today).first() })
        } finally {
            sql("DROP TRIGGER IF EXISTS fail_weight_insert")
        }
        compose.onNodeWithText("Сохранить").performClick()
        waitForText("1000,0 кг")
        assertEquals(1_000_000, runBlocking { repository.observeEntry(today).first()?.weightGrams })
    }

    @Test
    fun analyticsShowsEmptyAndSingleMeasurementAt320Dp() {
        openWeightHistory()
        waitForText("Статистика веса")
        scrollWeightHistory("weight-plot")
        compose.onNodeWithText("Пока недостаточно данных для графика").assertIsDisplayed()
        analyticsScreenshot("weight-chart-empty-light")

        runBlocking { repository.save(today, 78_200, Instant.EPOCH) }
        waitForText("Добавьте ещё измерения, чтобы увидеть изменение веса.")
        compose.onNodeWithTag("weight_chart_plot").performTouchInput { click(center) }
        compose.onNodeWithTag("weight_chart_selected")
            .assertTextContains("${historyDateFormatter.format(today)} · 78,2 кг").assertIsDisplayed()
        analyticsScreenshot("weight-chart-single-light")
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-night-xhdpi")
    fun periodSwitchingKeepsChartAndHistoryInSyncAndPointSelectionShowsStoredDate() {
        val oldest = today.minusYears(4)
        val entries = listOf(
            today to 78_600, oldest to 76_000, today.minusDays(68) to 78_000,
            today.minusDays(24) to 78_400, today.minusDays(23) to 78_100,
        )
        runBlocking { entries.forEach { (date, grams) -> repository.save(date, grams, Instant.EPOCH) } }
        openWeightHistory()
        waitForText("Статистика веса")
        scrollWeightHistory("chart")
        compose.onNodeWithText("7 дней").assertIsSelected()
        chooseWeightPeriod("30 дней")
        scrollWeightHistory(weightId(today.minusDays(24)))
        compose.onNodeWithTag("weight_measurement_${today.minusDays(24)}").assertIsDisplayed()
        scrollWeightHistory("chart")
        chooseWeightPeriod("90 дней")
        scrollWeightHistory(weightId(today.minusDays(68)))
        compose.onNodeWithTag("weight_measurement_${today.minusDays(68)}").assertIsDisplayed()
        scrollWeightHistory("chart")
        chooseWeightPeriod("7 дней")
        chooseWeightPeriod("Всё время")
        scrollWeightHistory(weightId(oldest))
        compose.onNodeWithTag("weight_measurement_$oldest").assertIsDisplayed()
        scrollWeightHistory("weight-plot")
        compose.onNodeWithTag("weight_chart_plot").performTouchInput {
            click(Offset(width * 0.03f, height * 0.94f))
        }
        compose.onNodeWithTag("weight_chart_selected")
            .assertTextContains("${historyDateFormatter.format(oldest)} · 76,0 кг").assertIsDisplayed()
        analyticsScreenshot("weight-chart-all-dark")
        scrollWeightHistory("measurements")
        compose.onNodeWithText("Измерения за период").assertIsDisplayed()
        analyticsScreenshot("weight-measurements-dark")
    }

    @Test
    fun editingDeletingAndBackdatingRefreshesBothWeeksAndTheChart() {
        val previousSunday = today.with(previousOrSame(DayOfWeek.MONDAY)).minusDays(1)
        val entry = runBlocking {
            repository.save(today, 78_300, Instant.EPOCH)
            repository.save(previousSunday, 78_000, Instant.EPOCH)
            checkNotNull(repository.observeEntry(today).first())
        }
        openWeightHistory()
        waitForText("Статистика веса")
        scrollWeightHistory("weekly-statistics")
        waitForText("Изменение среднего: +0,3 кг")
        compose.onNodeWithText("Измерений на этой неделе: 1").assertIsDisplayed()
        analyticsScreenshot("weight-weekly-light")

        runBlocking { repository.edit(entry.id, 77_700) }
        waitForText("Изменение среднего: −0,3 кг")
        scrollWeightHistory("chart")
        chooseWeightPeriod("Всё время")
        scrollWeightHistory("weight-plot")
        compose.onNodeWithTag("weight_chart_plot").performTouchInput {
            click(Offset(width * 0.97f, height * 0.94f))
        }
        compose.onNodeWithTag("weight_chart_selected")
            .assertTextContains("${historyDateFormatter.format(today)} · 77,7 кг")

        runBlocking { repository.delete(entry.id) }
        waitForText("Добавьте ещё измерения, чтобы увидеть изменение веса.")
        compose.onNodeWithTag("weight_chart_selected").assertDoesNotExist()
        scrollWeightHistory("weekly-statistics")
        waitForText("Измерений на этой неделе: 0")
        waitForText("Для сравнения нужны измерения за обе недели.")

        runBlocking { repository.save(previousSunday.minusDays(2), 78_400, Instant.now()) }
        waitForText("Среднее за прошлую неделю: 78,2 кг")
        scrollWeightHistory(weightId(previousSunday.minusDays(2)))
        compose.onNodeWithTag("weight_measurement_${previousSunday.minusDays(2)}").assertIsDisplayed()
    }

    @Test
    fun initialWeightAndWeeklyHistoryAreAccessibleAt320DpInLightTheme() {
        verifyWeeklyModes("light")
        val earlier = today.minusYears(5)
        runBlocking { repository.save(earlier, 81_100, Instant.now()) }
        scrollWeightHistory("weight-summary")
        waitForText("Исходный вес: 81,1 кг")
        compose.onNodeWithText("Общее изменение: −2,9 кг").assertIsDisplayed()
        runBlocking { repository.delete(weightId(earlier)) }
        waitForText("Исходный вес: 80,5 кг")
        compose.onNodeWithText("Общее изменение: −2,3 кг").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-night-xhdpi")
    fun initialWeightAndWeeklyHistoryAreAccessibleAt320DpInDarkTheme() {
        verifyWeeklyModes("dark")
    }

    private fun verifyWeeklyModes(theme: String) {
        val monday = today.with(previousOrSame(DayOfWeek.MONDAY))
        val previous = monday.minusWeeks(1)
        val gap = monday.minusWeeks(2)
        val oldest = monday.minusWeeks(3)
        runBlocking {
            repository.save(oldest, 80_500, Instant.EPOCH)
            repository.save(previous, 78_500, Instant.EPOCH)
            repository.save(previous.plusDays(2), 78_200, Instant.EPOCH)
            repository.save(previous.plusDays(4), 78_400, Instant.EPOCH)
            repository.save(today, 78_200, Instant.EPOCH)
        }
        openWeightHistory()
        waitForText("Статистика веса")
        scrollWeightHistory("weight-summary")
        compose.onNodeWithText("Исходный вес: 80,5 кг").assertIsDisplayed()
        compose.onNodeWithText("Последний вес: 78,2 кг").assertIsDisplayed()
        compose.onNodeWithText("Общее изменение: −2,3 кг").assertIsDisplayed()
        analyticsScreenshot("weight-summary-$theme")
        scrollWeightHistory("weekly-statistics")
        compose.onNodeWithText("Среднее за текущую неделю: 78,2 кг").assertIsDisplayed()
        compose.onNodeWithText("Среднее за прошлую неделю: 78,4 кг").assertIsDisplayed()
        compose.onNodeWithText("Изменение среднего: −0,2 кг").assertIsDisplayed()

        scrollWeightHistory("chart")
        compose.onNodeWithText("Измерения").assertIsSelected()
        chooseWeightPeriod("30 дней")
        scrollWeightHistory("weight-plot")
        compose.onNodeWithTag("weight_chart_plot").assertIsDisplayed()
        analyticsScreenshot("weight-measurement-mode-$theme")
        scrollWeightHistory("chart")
        compose.onNodeWithText("Среднее за неделю").performClick().assertIsSelected()
        compose.onNodeWithText("30 дней").assertIsSelected()
        scrollWeightHistory("weight-plot")
        compose.onNodeWithTag("weight_chart_plot").assertIsDisplayed()
        analyticsScreenshot("weight-weekly-mode-$theme")

        compose.onNodeWithTag("weight_chart_plot").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("weight_chart_selected").assertTextContains("80,5 кг", substring = true)
        compose.onNodeWithContentDescription("Следующая неделя с измерениями").performClick()
        compose.onNodeWithTag("weight_chart_selected").assertTextContains("78,4 кг", substring = true)
        compose.onNodeWithContentDescription("Предыдущая неделя с измерениями").performClick()
        compose.onNodeWithTag("weight_chart_selected").assertTextContains("80,5 кг", substring = true)

        val dates = DateTimeFormatter.ofPattern("dd.MM.uuuu")
        fun weekLabel(start: LocalDate) = "${dates.format(start)} – ${dates.format(start.plusDays(6))}"
        scrollWeightHistory("weight-week-$previous")
        compose.onNodeWithText(weekLabel(previous)).assertIsDisplayed()
        compose.onNodeWithText("Средний вес: 78,4 кг").assertIsDisplayed()
        compose.onNodeWithText("Измерений: 3").assertIsDisplayed()
        scrollWeightHistory("weight-week-$gap")
        compose.onNodeWithText(weekLabel(gap)).assertIsDisplayed()
        val gapRow = hasAnyAncestor(hasTestTag("weight-week-$gap"))
        compose.onNode(gapRow and hasText("Нет измерений")).assertIsDisplayed()
        compose.onNode(gapRow and hasText("Измерений: 0")).assertIsDisplayed()
        analyticsScreenshot("weight-week-list-$theme")

        scrollWeightHistory("chart")
        for (period in listOf("90 дней", "Всё время", "7 дней")) chooseWeightPeriod(period)
        compose.onNodeWithText("Измерения").performClick().assertIsSelected()
        compose.onNodeWithText("7 дней").assertIsSelected()
    }

    private fun chooseWeightPeriod(label: String) {
        compose.onNodeWithText(label).assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(label).fetchSemanticsNodes()
                .any { it.config.getOrNull(SemanticsProperties.Selected) == true }
        }
    }

    private fun weightId(date: LocalDate): Long = runBlocking {
        checkNotNull(repository.observeEntry(date).first()).id
    }

    private fun scrollWeightHistory(key: Any) {
        compose.onNodeWithTag("weight_history_list").performScrollToKey(key)
    }

    private fun analyticsScreenshot(name: String) = screenshot(name, directoryVariable = "DAYBALANCE_WEIGHT_ANALYTICS_SCREENSHOTS")

    private fun sql(statement: String) = runBlocking {
        withContext(Dispatchers.IO) { database.openHelper.writableDatabase.execSQL(statement) }
    }

    private fun save(input: String) {
        compose.onNodeWithTag("weight_input").performTextReplacement(input)
        compose.onNodeWithText("Сохранить").performClick()
    }

    private fun deleteMeasurement() {
        compose.onNodeWithText("Удалить").performClick()
        compose.onNodeWithText("Удалить измерение веса?").assertIsDisplayed()
        compose.onNodeWithTag("weight_dialog_confirm").performClick()
    }

    private fun openWeightHistory() {
        compose.onNodeWithTag("bottom_tab_history").performClick()
        compose.onNodeWithTag("history_tab_weight").performClick()
    }

    private fun openToday() = compose.onNodeWithTag("bottom_tab_today").performClick()
    private fun previousDay() = compose.onNodeWithContentDescription("Предыдущий день").performClick()

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun calendarDay(date: LocalDate): SemanticsMatcher {
        val dateLabel = historyDateFormatter.format(date)
        val pattern = Regex("(?<!\\d)${Regex.escape(dateLabel)}(?!\\d)")
        return SemanticsMatcher("день $dateLabel") { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { pattern.containsMatchIn(it.text) }
        }
    }

    private fun chooseMeasurementDate(displayed: LocalDate, date: LocalDate) {
        compose.onNodeWithTag("weight_edit_date").performClick()
        chooseCalendarDay("weight_edit_calendar", displayed, date)
    }

    private fun chooseCalendarDay(tag: String, displayed: LocalDate, date: LocalDate) {
        val calendar = hasTestTag(tag)
        compose.onNode(calendar).assertIsDisplayed()
        val month = YearMonth.from(displayed)
        val target = YearMonth.from(date)
        if (target != month) {
            val direction = if (target < month) "предыдущему" else "следующему"
            compose.onNodeWithContentDescription("Перейти к $direction месяцу").performClick()
        }
        compose.onNode(calendarDay(date) and hasAnyAncestor(calendar)).assertIsDisplayed().performClick()
        compose.onNodeWithText("Выбрать").assertIsDisplayed().performClick()
    }

    private fun screenshot(
        name: String,
        dialog: Boolean = false,
        directoryVariable: String = "DAYBALANCE_WEIGHT_SCREENSHOTS",
    ) {
        val path = System.getenv(directoryVariable) ?: return
        val directory = File(path).apply { mkdirs() }
        val bitmap = compose.runOnIdle {
            val activityView = compose.activity.window.decorView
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
        bitmap.recycle()
    }
}
