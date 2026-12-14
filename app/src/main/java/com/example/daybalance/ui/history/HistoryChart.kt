package com.example.daybalance.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.daybalance.R
import com.example.daybalance.domain.statistics.HistoryPeriod
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun HistoryPeriodSelector(selected: HistoryPeriod, onSelect: (HistoryPeriod) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        HistoryPeriod.entries.forEach { period ->
            val label = when (period) {
                HistoryPeriod.WEEK -> R.string.weight_period_week
                HistoryPeriod.MONTH -> R.string.weight_period_month
                HistoryPeriod.QUARTER -> R.string.weight_period_quarter
                HistoryPeriod.ALL -> R.string.weight_period_all
            }
            FilterChip(
                selected = period == selected,
                onClick = { onSelect(period) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}

internal fun DrawScope.drawHistoryChartGrid(color: Color, verticalInset: Float, horizontalInset: Float) {
    for (y in listOf(verticalInset, size.height / 2, size.height - verticalInset)) {
        drawLine(color, Offset(horizontalInset, y), Offset(size.width - horizontalInset, y), 1.dp.toPx())
    }
}

@Composable
internal fun DailyHistoryChart(
    dates: LongRange,
    tag: String,
    onOpenDay: (LocalDate) -> Unit,
    describe: @Composable (Long) -> String,
    draw: DrawScope.(Long) -> Unit,
) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    val openRecords = stringResource(R.string.statistics_open_day)
    val count = (dates.last - dates.first + 1).toInt()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val dayWidth = if (count <= 7) (maxWidth / count).coerceIn(36.dp, 64.dp) else 48.dp
        // The scroll index is an offset from today. At midnight index zero stays on the latest day.
        LazyRow(Modifier.fillMaxWidth().testTag(tag), reverseLayout = true) {
            items(count = count) { index ->
                val day = dates.last - index
                val date = LocalDate.ofEpochDay(day)
                val incomplete = index == 0
                val label = describe(day)
                val description = if (incomplete) stringResource(R.string.statistics_incomplete_date, label) else label
                Column(
                    modifier = Modifier.width(dayWidth)
                        .testTag("${tag}_${date}")
                        .clickable(role = Role.Button, onClickLabel = openRecords) { onOpenDay(date) }
                        .semantics { contentDescription = description },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Canvas(Modifier.fillMaxWidth().height(112.dp)) {
                        drawHistoryChartGrid(grid, 7.dp.toPx(), 0f)
                        draw(day)
                    }
                    Text(
                        text = shortDate.format(date) + if (incomplete) "*" else "",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
            }
        }
    }
    Text(stringResource(R.string.statistics_chart_today), style = MaterialTheme.typography.bodySmall)
    Text(stringResource(R.string.statistics_chart_open), style = MaterialTheme.typography.bodySmall)
}

private val shortDate = DateTimeFormatter.ofPattern("dd.MM")
