package com.example.daybalance.ui.history

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.daybalance.R
import com.example.daybalance.ui.accounting.AccountingDayLoadNotice
import com.example.daybalance.ui.accounting.AccountingDayLoader
import com.example.daybalance.ui.weight.WeightHistoryContent
import java.time.LocalDate

private enum class HistoryCategory(
    val label: Int,
    val testTag: String,
) {
    WATER(R.string.history_category_water, "history_tab_water"),
    WEIGHT(R.string.history_category_weight, "history_tab_weight"),
    FOOD(R.string.history_category_food, "history_tab_food"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryScreen(accountingDays: AccountingDayLoader) {
    val schedule by accountingDays.state.collectAsStateWithLifecycle()
    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    var waterStatisticsOpen by rememberSaveable { mutableStateOf(false) }
    var foodStatisticsOpen by rememberSaveable { mutableStateOf(false) }
    var waterChartDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var foodChartDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val categories = HistoryCategory.entries
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.screen_history)) },
            // The outer Scaffold already applies the system bar insets for the content.
            windowInsets = WindowInsets(0, 0, 0, 0),
        )
        TabRow(selectedTabIndex = selectedIndex) {
            categories.forEachIndexed { index, category ->
                Tab(
                    selected = selectedIndex == index,
                    onClick = { selectedIndex = index },
                    text = { Text(stringResource(category.label)) },
                    modifier = Modifier.testTag(category.testTag),
                )
            }
        }
        AccountingDayLoadNotice(schedule, accountingDays::retry)
        val context = LocalContext.current
        if (schedule.last == null && categories[selectedIndex] != HistoryCategory.WEIGHT) return@Column
        when (categories[selectedIndex]) {
            HistoryCategory.WATER -> {
                val historyViewModel: HistoryViewModel = viewModel(
                    factory = HistoryViewModel.factory(context, accountingDays),
                )
                HistoryModeSelector(waterStatisticsOpen) { waterStatisticsOpen = it }
                if (waterStatisticsOpen) {
                    val openWaterDay: (LocalDate) -> Unit = { date ->
                        val today = schedule.last?.range?.date
                        if (today != null && date <= today) {
                            historyViewModel.selectDate(date)
                            waterChartDay = date.toEpochDay()
                            waterStatisticsOpen = false
                        }
                    }
                    HistoryStatisticsContent(
                        historyViewModel.statistics,
                        chart = { data -> WaterStatisticsChart(data, openWaterDay) },
                        summary = { WaterStatisticsSummary(it) },
                        calendar = { WaterGoalCalendarContent(historyViewModel.goalCalendar, openWaterDay) },
                    )
                } else {
                    val state by historyViewModel.uiState.collectAsStateWithLifecycle()
                    val action by historyViewModel.action.collectAsStateWithLifecycle()
                    WaterHistoryContent(
                        state = state,
                        onSelectDate = historyViewModel::selectDate,
                        onPreviousDay = historyViewModel::previousDay,
                        onNextDay = historyViewModel::nextDay,
                        onRetry = historyViewModel::retry,
                        onAddWater = historyViewModel::addWater,
                        onEditWater = historyViewModel::editWater,
                        onDeleteWater = historyViewModel::deleteWater,
                        fromChart = waterChartDay == state.date.toEpochDay(),
                        canWrite = schedule.canWrite,
                    )
                    action?.let {
                        if (schedule.canWrite || it.mutation is HistoryMutation.Delete) {
                            WaterHistoryDialog(it, historyViewModel)
                        }
                    }
                }
            }
            HistoryCategory.FOOD -> {
                val foodViewModel: FoodHistoryViewModel = viewModel(
                    factory = FoodHistoryViewModel.factory(context, accountingDays),
                )
                HistoryModeSelector(foodStatisticsOpen) { foodStatisticsOpen = it }
                if (foodStatisticsOpen) {
                    HistoryStatisticsContent(
                        foodViewModel.statistics,
                        chart = { data ->
                            FoodStatisticsChart(data) { date ->
                                foodViewModel.selectDate(date)
                                foodChartDay = date.toEpochDay()
                                foodStatisticsOpen = false
                            }
                        },
                        summary = { FoodStatisticsSummary(it) },
                    )
                } else {
                    val state by foodViewModel.uiState.collectAsStateWithLifecycle()
                    val action by foodViewModel.action.collectAsStateWithLifecycle()
                    FoodHistoryContent(
                        state, foodViewModel,
                        fromChart = foodChartDay == state.date.toEpochDay(),
                        canWrite = schedule.canWrite,
                    )
                    action?.let {
                        if (schedule.canWrite || it.mutation is FoodHistoryMutation.Delete) {
                            FoodHistoryDialog(it, foodViewModel)
                        }
                    }
                }
            }
            HistoryCategory.WEIGHT -> {
                val historyViewModel: HistoryViewModel = viewModel(
                    factory = HistoryViewModel.factory(context, accountingDays),
                )
                val analytics by historyViewModel.weightAnalytics.collectAsStateWithLifecycle()
                WeightHistoryContent(
                    analytics, historyViewModel::selectWeightPeriod, historyViewModel::retryWeightAnalytics,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryModeSelector(statistics: Boolean, onSelect: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        SegmentedButton(
            selected = !statistics,
            onClick = { onSelect(false) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            label = { Text(stringResource(R.string.history_mode_entries)) },
        )
        SegmentedButton(
            selected = statistics,
            onClick = { onSelect(true) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            label = { Text(stringResource(R.string.history_mode_statistics)) },
        )
    }
}
