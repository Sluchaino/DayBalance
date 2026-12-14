package com.example.daybalance.ui.history

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import com.example.daybalance.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val russianLocale = Locale.forLanguageTag("ru-RU")
internal val historyDateFormatter = DateTimeFormatter.ofPattern("d MMMM uuuu", russianLocale)

@Composable
internal fun HistoryDateSelector(
    date: LocalDate,
    today: LocalDate,
    calendarTag: String,
    onSelectDate: (LocalDate) -> Unit,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    enabled: Boolean = true,
) {
    var calendarOpen by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onPreviousDay,
            enabled = enabled && date > earliestHistoryDate,
            modifier = Modifier.testTag("$calendarTag-previous-day"),
        ) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.history_previous_day),
            )
        }
        val dateLabel = historyDateFormatter.format(date)
        val chooseDate = stringResource(R.string.history_choose_date, dateLabel)
        OutlinedButton(
            modifier = Modifier.weight(1f).semantics { contentDescription = chooseDate },
            onClick = { calendarOpen = true },
            enabled = enabled,
        ) {
            Text(dateLabel, textAlign = TextAlign.Center)
        }
        IconButton(onClick = onNextDay, enabled = enabled && date < today) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.history_next_day),
            )
        }
    }

    if (calendarOpen && enabled) {
        HistoryCalendar(
            date = date,
            today = today,
            calendarTag = calendarTag,
            onDismiss = { calendarOpen = false },
            onConfirm = { date ->
                calendarOpen = false
                onSelectDate(date)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryCalendar(
    date: LocalDate,
    today: LocalDate,
    calendarTag: String,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val russianConfiguration = remember(configuration) {
        Configuration(configuration).apply { setLocale(russianLocale) }
    }
    val russianContext = remember(context, russianConfiguration) {
        context.createConfigurationContext(russianConfiguration)
    }

    CompositionLocalProvider(
        LocalConfiguration provides russianConfiguration,
        LocalContext provides russianContext,
    ) {
        val latestToday by rememberUpdatedState(today)
        val selectableDates = remember {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    calendarDate(utcTimeMillis) <= latestToday

                override fun isSelectableYear(year: Int): Boolean = year <= latestToday.year
            }
        }
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            yearRange = earliestHistoryDate.year..today.year,
            selectableDates = selectableDates,
        )
        val selected = picker.selectedDateMillis?.let(::calendarDate)
        DatePickerDialog(
            onDismissRequest = onDismiss,
            modifier = Modifier.fitCalendarDialog(),
            confirmButton = {
                TextButton(
                    enabled = selected != null && selected <= today,
                    onClick = { selected?.let(onConfirm) },
                ) { Text(stringResource(R.string.history_confirm_date)) }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.water_dialog_cancel)) }
            },
        ) {
            // The dialog creates its own Android composition with the system locale.
            CompositionLocalProvider(
                LocalConfiguration provides russianConfiguration,
                LocalContext provides russianContext,
            ) {
                DatePicker(
                    state = picker,
                    modifier = Modifier.verticalScroll(rememberScrollState()).testTag(calendarTag),
                    title = null,
                    headline = null,
                    showModeToggle = false,
                )
            }
        }
    }
}

// Material 3 measures this dialog at 360 dp even when the window is narrower.
private fun Modifier.fitCalendarDialog(): Modifier = layout { measurable, constraints ->
    val preferredWidth = 360.dp.roundToPx()
    if (constraints.maxWidth >= preferredWidth) {
        val dialog = measurable.measure(constraints)
        layout(dialog.width, dialog.height) { dialog.placeRelative(0, 0) }
    } else {
        val width = constraints.maxWidth
        val scale = width.toFloat() / preferredWidth
        val dialog = measurable.measure(constraints.copy(minWidth = preferredWidth, maxWidth = preferredWidth))
        val height = constraints.constrainHeight((dialog.height * scale).roundToInt())
        layout(width, height) {
            dialog.placeRelativeWithLayer(0, 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = scale
                scaleY = scale
            }
        }
    }
}

// Material DatePicker represents calendar days as midnight UTC, independent of the device zone.
private fun calendarDate(utcTimeMillis: Long): LocalDate =
    Instant.ofEpochMilli(utcTimeMillis).atOffset(ZoneOffset.UTC).toLocalDate()
