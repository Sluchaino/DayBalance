package com.example.daybalance.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.daybalance.R
import com.example.daybalance.domain.statistics.WaterGoalCalendar
import com.example.daybalance.domain.statistics.WaterGoalCalendarDay
import com.example.daybalance.domain.statistics.WaterGoalDayStatus
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun WaterGoalCalendarContent(state: WaterGoalCalendarState, onOpenDay: (LocalDate) -> Unit) {
    val load by state.load.collectAsStateWithLifecycle()
    Card(Modifier.fillMaxWidth().testTag("water_goal_calendar")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.water_calendar_title), style = MaterialTheme.typography.titleMedium)
            when (val current = load) {
                WaterGoalCalendarLoad.Loading -> Box(
                    Modifier.fillMaxWidth().heightIn(min = 300.dp), contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                WaterGoalCalendarLoad.Error -> {
                    Text(stringResource(R.string.water_calendar_load_error))
                    TextButton(onClick = state::retry) {
                        Text(stringResource(R.string.water_calendar_retry))
                    }
                }
                is WaterGoalCalendarLoad.Ready -> CalendarMonth(current.calendar, state::selectMonth, onOpenDay)
            }
        }
    }
}

private val calendarLocale = Locale.forLanguageTag("ru-RU")
private val monthFormatter = DateTimeFormatter.ofPattern("LLLL uuuu", calendarLocale)

@Composable
private fun CalendarMonth(
    calendar: WaterGoalCalendar,
    onSelectMonth: (YearMonth) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
) {
    val previous = calendar.previousMonth
    val next = calendar.nextMonth
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { previous?.let(onSelectMonth) }, enabled = previous != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.water_calendar_previous))
        }
        Text(
            monthFormatter.format(calendar.month).replaceFirstChar { it.titlecase(calendarLocale) },
            modifier = Modifier.weight(1f).testTag("water_calendar_month"),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleSmall,
        )
        IconButton(onClick = { next?.let(onSelectMonth) }, enabled = next != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.water_calendar_next))
        }
    }
    Row {
        for (weekday in DayOfWeek.entries) {
            Text(
                weekday.getDisplayName(TextStyle.SHORT, calendarLocale),
                modifier = Modifier.weight(1f).clearAndSetSemantics {},
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    calendar.weeks.forEachIndexed { index, week ->
        Row(Modifier.fillMaxWidth().testTag("water_calendar_week_$index")) {
            for (day in week) {
                Box(Modifier.weight(1f).height(44.dp), contentAlignment = Alignment.Center) {
                    if (day != null) CalendarDay(day, day.date == calendar.today, onOpenDay)
                }
            }
        }
    }
    for (statuses in WaterGoalDayStatus.entries.chunked(2)) {
        Row(Modifier.fillMaxWidth()) {
            for (status in statuses) {
                val (background, _) = statusColors(status)
                Row(
                    Modifier.weight(1f).padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(10.dp).background(background, CircleShape))
                    Text(stringResource(status.label), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun CalendarDay(day: WaterGoalCalendarDay, today: Boolean, onOpenDay: (LocalDate) -> Unit) {
    val (background, foreground) = statusColors(day.status)
    val date = historyDateFormatter.format(day.date)
    val status = stringResource(day.status?.label ?: R.string.water_calendar_future)
    val description = if (today && day.status != WaterGoalDayStatus.TODAY) {
        stringResource(R.string.water_calendar_current_description, date, status)
    } else {
        stringResource(R.string.water_calendar_day_description, date, status)
    }
    val outline = if (today) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier
    Box(
        Modifier
            .testTag("water_calendar_day_${day.date}")
            .fillMaxWidth()
            .height(44.dp)
            .semantics { contentDescription = description }
            .clickable(enabled = day.canOpen) { onOpenDay(day.date) }
            .padding(horizontal = 2.dp, vertical = 5.dp)
            .clip(CircleShape)
            .background(background)
            .then(outline),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            day.date.dayOfMonth.toString(), Modifier.clearAndSetSemantics {},
            color = foreground, style = MaterialTheme.typography.labelMedium,
        )
    }
}

private val WaterGoalDayStatus.label: Int
    get() = when (this) {
        WaterGoalDayStatus.ACHIEVED -> R.string.water_calendar_achieved
        WaterGoalDayStatus.MISSED -> R.string.water_calendar_missed
        WaterGoalDayStatus.TODAY -> R.string.water_calendar_today
        WaterGoalDayStatus.NO_GOAL -> R.string.water_calendar_no_goal
    }

@Composable
private fun statusColors(status: WaterGoalDayStatus?) = with(MaterialTheme.colorScheme) {
    when (status) {
        WaterGoalDayStatus.ACHIEVED -> primaryContainer to onPrimaryContainer
        WaterGoalDayStatus.MISSED -> errorContainer to onErrorContainer
        WaterGoalDayStatus.TODAY -> tertiaryContainer to onTertiaryContainer
        WaterGoalDayStatus.NO_GOAL -> onSurface.copy(alpha = 0.16f) to onSurface
        null -> surfaceContainerHighest to onSurfaceVariant.copy(alpha = 0.55f)
    }
}
