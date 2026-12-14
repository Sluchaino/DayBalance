package com.example.daybalance.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.daybalance.R
import com.example.daybalance.domain.statistics.FoodStatistics
import com.example.daybalance.domain.statistics.WaterStatistics
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale

@Composable
internal fun <T> HistoryStatisticsContent(
    statistics: HistoryStatisticsState<T>,
    chart: @Composable (T) -> Unit,
    summary: @Composable (T) -> Unit,
    calendar: (@Composable () -> Unit)? = null,
) {
    val period by statistics.period.collectAsStateWithLifecycle()
    val load by statistics.load.collectAsStateWithLifecycle()
    key(period) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("history_statistics_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { HistoryPeriodSelector(period, statistics::selectPeriod) }
            when (val state = load) {
                StatisticsLoad.Loading -> item { CircularProgressIndicator() }
                StatisticsLoad.Error -> item {
                    Text(stringResource(R.string.statistics_load_error))
                    TextButton(onClick = statistics::retry) { Text(stringResource(R.string.history_retry)) }
                }
                is StatisticsLoad.Ready -> if (state.period == period) {
                    item { chart(state.data) }
                    item { summary(state.data) }
                }
            }
            if (calendar != null) item(key = "water_goal_calendar") { calendar() }
        }
    }
}

@Composable
internal fun WaterStatisticsSummary(data: WaterStatistics) {
    StatisticsCard(R.string.statistics_summary) {
        val average = data.averageMl
        if (average == null) {
            Text(stringResource(R.string.statistics_water_total_missing))
        } else {
            Text(stringResource(R.string.statistics_water_total, data.totalMl))
            Text(stringResource(R.string.statistics_water_average, decimal(average)))
        }
        Text(stringResource(R.string.statistics_recorded_days, data.totals.size))
        val percent = data.achievementPercent
        if (percent != null) {
            Text(stringResource(R.string.statistics_goals_achieved, data.achievedDays, data.completedGoalDays))
            Text(stringResource(R.string.history_percentage, percent))
        } else {
            Text(stringResource(R.string.statistics_goals_unavailable))
        }
        val today = data.dates.last
        val goal = data.goals.goalOn(today)
        if (goal != null) {
            val volume = data.totals[today]
            val label = when {
                volume == null -> stringResource(R.string.statistics_today_without_entries, goal)
                volume >= goal -> stringResource(R.string.statistics_today_goal_achieved, volume, goal)
                else -> stringResource(R.string.statistics_today_goal_progress, volume, goal)
            }
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun FoodStatisticsSummary(data: FoodStatistics) {
    StatisticsCard(R.string.statistics_summary) {
        Text(stringResource(R.string.statistics_food_main, data.main))
        Text(stringResource(R.string.statistics_food_snack, data.snack))
        Text(stringResource(R.string.statistics_food_total, data.total))
        Text(stringResource(R.string.statistics_recorded_days, data.counts.size))
        data.average?.let { Text(stringResource(R.string.statistics_food_average, decimal(it))) }
    }
}

@Composable
internal fun WaterStatisticsChart(data: WaterStatistics, onOpenDay: (LocalDate) -> Unit) {
    val colors = MaterialTheme.colorScheme
    StatisticsCard(R.string.statistics_water_chart) {
        if (data.totals.isEmpty() && data.goals.maximum == 0L) {
            Text(stringResource(R.string.statistics_water_empty))
        } else {
            ChartLegend(R.string.statistics_water_series, R.string.statistics_goal_series)
            Text(stringResource(R.string.statistics_water_scale, data.chartMaximum), style = MaterialTheme.typography.labelSmall)
            DailyHistoryChart(data.dates, "statistics_water_chart", onOpenDay, describe = { day ->
                val date = historyDateFormatter.format(LocalDate.ofEpochDay(day))
                val volume = data.totals[day]?.let { stringResource(R.string.water_today_volume, it) }
                    ?: stringResource(R.string.statistics_water_no_volume)
                val goal = data.goals.goalOn(day)
                if (goal == null) stringResource(R.string.statistics_water_point, date, volume)
                else stringResource(R.string.statistics_water_goal_point, date, volume, goal)
            }) { day ->
                drawDailyLine(day, data.dates, data.chartMaximum, colors.tertiary, 4f, data.goals::goalOn)
                drawDailyLine(day, data.dates, data.chartMaximum, colors.primary, 2f) { data.totals[it] }
            }
        }
    }
}

@Composable
internal fun FoodStatisticsChart(data: FoodStatistics, onOpenDay: (LocalDate) -> Unit) {
    val colors = MaterialTheme.colorScheme
    StatisticsCard(R.string.statistics_food_chart) {
        if (data.counts.isEmpty()) {
            Text(stringResource(R.string.statistics_food_empty))
        } else {
            ChartLegend(R.string.food_type_main, R.string.food_type_snack)
            Text(stringResource(R.string.statistics_food_scale, data.chartMaximum), style = MaterialTheme.typography.labelSmall)
            DailyHistoryChart(data.dates, "statistics_food_chart", onOpenDay, describe = { day ->
                val counts = data.counts[day]
                stringResource(
                    R.string.statistics_food_point,
                    historyDateFormatter.format(LocalDate.ofEpochDay(day)), counts?.main ?: 0L, counts?.snack ?: 0L,
                )
            }) { day ->
                val counts = data.counts[day]
                val bottom = chartY(0, data.chartMaximum)
                drawFoodBar(counts?.main ?: 0L, data.chartMaximum, size.width / 2 - 8.dp.toPx(), bottom, colors.primary)
                drawFoodBar(counts?.snack ?: 0L, data.chartMaximum, size.width / 2 + 8.dp.toPx(), bottom, colors.tertiary)
            }
        }
    }
}

private fun DrawScope.drawFoodBar(value: Long, maximum: Long, x: Float, bottom: Float, color: Color) {
    if (value == 0L) return
    val top = chartY(value, maximum)
    drawRect(color, Offset(x - 5.dp.toPx(), top), Size(10.dp.toPx(), bottom - top))
}

private fun DrawScope.drawDailyLine(
    day: Long,
    dates: LongRange,
    maximum: Long,
    color: Color,
    strokeDp: Float,
    valueAt: (Long) -> Long?,
) {
    val value = valueAt(day) ?: return
    val y = chartY(value, maximum)
    val center = Offset(size.width / 2, y)
    if (day > dates.first) valueAt(day - 1)?.let { previous ->
        drawLine(color, Offset(0f, (y + chartY(previous, maximum)) / 2), center, strokeDp.dp.toPx())
    }
    if (day < dates.last) valueAt(day + 1)?.let { next ->
        drawLine(color, center, Offset(size.width, (y + chartY(next, maximum)) / 2), strokeDp.dp.toPx())
    }
    drawCircle(color, (strokeDp + 1).dp.toPx(), center)
}

private fun DrawScope.chartY(value: Long, maximum: Long): Float {
    val inset = 7.dp.toPx()
    return size.height - inset - (size.height - 2 * inset) * (value.toDouble() / maximum).toFloat()
}

@Composable
private fun ChartLegend(first: Int, second: Int) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("● ${stringResource(first)}", color = MaterialTheme.colorScheme.primary)
        Text("● ${stringResource(second)}", color = MaterialTheme.colorScheme.tertiary)
    }
}

@Composable
private fun StatisticsCard(title: Int, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

private fun decimal(value: Double): String =
    NumberFormat.getNumberInstance(Locale.forLanguageTag("ru-RU")).apply { maximumFractionDigits = 2 }.format(value)
