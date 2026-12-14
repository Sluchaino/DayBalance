package com.example.daybalance.ui.weight

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.daybalance.R
import com.example.daybalance.domain.model.WeightEntry
import com.example.daybalance.domain.weight.WeightChartPoint
import com.example.daybalance.domain.weight.WeightChartSeries
import com.example.daybalance.domain.weight.WeightPeriod
import com.example.daybalance.domain.weight.WeightWeek
import com.example.daybalance.domain.weight.WeeklyWeightStatistics
import com.example.daybalance.ui.history.WeightAnalyticsState
import com.example.daybalance.ui.history.HistoryPeriodSelector
import com.example.daybalance.ui.history.drawHistoryChartGrid
import com.example.daybalance.ui.history.historyDateFormatter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
internal fun WeightSummaryCard(data: WeightAnalyticsState) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.weight_statistics_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.weight_initial, weightValueOrEmpty(data.initialGrams)))
            Text(stringResource(R.string.weight_latest, weightValueOrEmpty(data.latestGrams)))
            val change = data.changeGrams
            Text(
                if (change == null) stringResource(R.string.weight_total_change_empty)
                else stringResource(R.string.weight_total_change, formatWeightChange(change)),
            )
        }
    }
}

@Composable
internal fun WeeklyWeightCard(statistics: WeeklyWeightStatistics) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.weight_weekly_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.weight_current_week, weightValueOrEmpty(statistics.currentAverageGrams)))
            Text(stringResource(R.string.weight_week_count, statistics.currentCount))
            Text(stringResource(R.string.weight_previous_week, weightValueOrEmpty(statistics.previousAverageGrams)))
            Text(stringResource(R.string.weight_previous_week_count, statistics.previousCount))
            val difference = statistics.differenceGrams
            Text(
                if (difference == null) stringResource(R.string.weight_week_no_comparison)
                else stringResource(R.string.weight_week_difference, formatWeightChange(difference)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun weightValueOrEmpty(grams: Int?): String =
    if (grams == null) stringResource(R.string.weight_week_no_measurements)
    else stringResource(R.string.weight_value, formatWeightKilograms(grams))

@Composable
internal fun weightMeasurementLabel(entry: WeightEntry): String = stringResource(
    R.string.weight_measurement_label,
    historyDateFormatter.format(entry.measurementDate),
    formatWeightKilograms(entry.weightGrams),
)

@Composable
internal fun WeightChartControls(
    period: WeightPeriod,
    weekly: Boolean,
    onChartChange: (Boolean) -> Unit,
    onPeriodChange: (WeightPeriod) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = !weekly,
                    onClick = { onChartChange(false) },
                    label = {
                        Text(stringResource(R.string.weight_chart_measurements), style = MaterialTheme.typography.labelMedium)
                    },
                )
                FilterChip(
                    selected = weekly,
                    onClick = { onChartChange(true) },
                    label = {
                        Text(stringResource(R.string.weight_chart_weekly), style = MaterialTheme.typography.labelMedium)
                    },
                )
            }
            HistoryPeriodSelector(period, onPeriodChange)
        }
    }
}

@Composable
internal fun WeightChartCard(data: WeightAnalyticsState, weekly: Boolean) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(if (weekly) R.string.weight_weekly_chart_title else R.string.weight_chart_title),
                style = MaterialTheme.typography.titleMedium,
            )
            val series = if (weekly) data.weeklyChart else data.measurementChart
            if (series.points.isEmpty()) {
                Text(stringResource(R.string.weight_chart_empty))
            } else {
                WeightPlot(series, data.period, weekly)
            }
        }
    }
}

private val chartDateFormatter = DateTimeFormatter.ofPattern("dd.MM.uuuu")
private val chartHeight = 136.dp

@Composable
internal fun WeightWeekRow(week: WeightWeek) {
    Column(
        Modifier.padding(vertical = 4.dp).testTag("weight-week-${week.monday}"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(weekDateRange(week.monday, week.sunday), style = MaterialTheme.typography.titleSmall)
        val average = week.displayAverageGrams
        if (average == null) {
            Text(stringResource(R.string.weight_week_empty))
        } else {
            Text(stringResource(R.string.weight_week_average, weightValueOrEmpty(average)))
        }
        Text(stringResource(R.string.weight_week_measurements, week.count))
    }
}

@Composable
private fun weekDateRange(monday: LocalDate, sunday: LocalDate) = stringResource(
    R.string.weight_week_dates,
    chartDateFormatter.format(monday),
    chartDateFormatter.format(sunday),
)

private fun chartGrams(grams: Double): Int = (grams / 100).roundToInt() * 100

@Composable
private fun WeightPlot(series: WeightChartSeries, period: WeightPeriod, weekly: Boolean) {
    val entries = series.points
    val plot = remember(series) { WeightPlotScale(series) }
    var selectedId by rememberSaveable(period, weekly) { mutableStateOf<Long?>(null) }
    var revealDetails by remember(period, weekly) { mutableStateOf(false) }
    val selected = remember(entries, selectedId) { entries.indexOfFirst { it.id == selectedId } }
    val colors = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelSmall
    val plotDescription = stringResource(if (weekly) R.string.weight_weekly_chart_title else R.string.weight_chart_title)
    val browsePoints = stringResource(
        if (weekly) R.string.weight_chart_browse_weeks else R.string.weight_chart_browse_points,
    )

    Text(stringResource(R.string.weight_chart_axis), style = labelStyle)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.height(chartHeight), verticalArrangement = Arrangement.SpaceBetween) {
            Text(formatWeightKilograms(chartGrams(series.maximumGrams)), style = labelStyle)
            Text(formatWeightKilograms(chartGrams(series.minimumGrams)), style = labelStyle)
        }
        Column(Modifier.weight(1f)) {
            Canvas(
                Modifier.fillMaxWidth().height(chartHeight).testTag("weight_chart_plot")
                    .semantics {
                        contentDescription = plotDescription
                        onClick(label = browsePoints) {
                            selectedId = entries.first().id
                            revealDetails = true
                            true
                        }
                    }
                    .pointerInput(plot) {
                        detectTapGestures { tap ->
                            val bounds = Size(size.width.toFloat(), size.height.toFloat())
                            val nearest = entries.minByOrNull { entry ->
                                (plot.position(entry, bounds, 7.dp.toPx()) - tap).getDistanceSquared()
                            }
                            if (nearest != null &&
                                (plot.position(nearest, bounds, 7.dp.toPx()) - tap).getDistanceSquared() <=
                                24.dp.toPx() * 24.dp.toPx()
                            ) {
                                selectedId = nearest.id
                                revealDetails = true
                            }
                        }
                    },
            ) {
                val inset = 7.dp.toPx()
                drawHistoryChartGrid(colors.outlineVariant, inset, inset)
                var previousDay: Long? = null
                var previousPoint = Offset.Zero
                entries.forEach { entry ->
                    val day = entry.date.toEpochDay()
                    val point = plot.position(entry, size, inset)
                    if (previousDay == day - (if (weekly) 7 else 1)) {
                        drawLine(colors.primary, previousPoint, point, 2.dp.toPx())
                    }
                    previousDay = day
                    previousPoint = point
                }
                entries.forEach { entry ->
                    drawCircle(colors.primary, radius = 3.dp.toPx(), center = plot.position(entry, size, inset))
                }
                entries.getOrNull(selected)?.let { entry ->
                    val point = plot.position(entry, size, inset)
                    drawCircle(colors.onSurface, radius = 6.dp.toPx(), center = point)
                    drawCircle(colors.surface, radius = 3.dp.toPx(), center = point)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 7.dp),
                horizontalArrangement = if (entries.size == 1) Arrangement.Center else Arrangement.SpaceBetween,
            ) {
                Text(chartDateFormatter.format(entries.first().date), style = labelStyle)
                if (entries.size > 1) Text(chartDateFormatter.format(entries.last().date), style = labelStyle)
            }
        }
    }
    if (entries.size == 1 && !weekly) {
        Text(stringResource(R.string.weight_chart_one), style = MaterialTheme.typography.bodySmall)
    }
    if (selected >= 0) {
        val details = remember { BringIntoViewRequester() }
        var detailsPlaced by remember { mutableStateOf(false) }
        LaunchedEffect(detailsPlaced, revealDetails) {
            if (detailsPlaced && revealDetails) {
                details.bringIntoView()
                revealDetails = false
            }
        }
        Row(
            modifier = Modifier.bringIntoViewRequester(details).onGloballyPositioned { detailsPlaced = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (entries.size > 1) {
                IconButton(onClick = { selectedId = entries[selected - 1].id }, enabled = selected > 0) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        stringResource(if (weekly) R.string.weight_chart_previous_week else R.string.weight_chart_previous_point),
                    )
                }
            }
            val point = entries[selected]
            val dateLabel = if (weekly) weekDateRange(point.date, point.date.plusDays(6))
                else historyDateFormatter.format(point.date)
            Text(
                stringResource(R.string.weight_measurement_label, dateLabel, formatWeightKilograms(chartGrams(point.grams))),
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("weight_chart_selected"),
                style = MaterialTheme.typography.bodySmall,
            )
            if (entries.size > 1) {
                IconButton(onClick = { selectedId = entries[selected + 1].id }, enabled = selected < entries.lastIndex) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        stringResource(if (weekly) R.string.weight_chart_next_week else R.string.weight_chart_next_point),
                    )
                }
            }
        }
    }
}

private class WeightPlotScale(private val series: WeightChartSeries) {
    private val firstDay = series.points.first().date.toEpochDay()
    private val daySpan = series.points.last().date.toEpochDay() - firstDay

    fun position(entry: WeightChartPoint, size: Size, inset: Float): Offset {
        val x = if (daySpan == 0L) 0.5f else (entry.date.toEpochDay() - firstDay).toFloat() / daySpan
        val y = ((series.maximumGrams - entry.grams) / (series.maximumGrams - series.minimumGrams)).toFloat()
        return Offset(inset + (size.width - 2 * inset) * x, inset + (size.height - 2 * inset) * y)
    }
}
