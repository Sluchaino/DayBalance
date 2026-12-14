package com.example.daybalance.ui.weight

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.daybalance.R
import com.example.daybalance.domain.weight.WeightPeriod
import com.example.daybalance.ui.history.HistoryCalendar
import com.example.daybalance.ui.history.HistoryDateSelector
import com.example.daybalance.ui.history.WeightAnalyticsState
import com.example.daybalance.ui.history.historyDateFormatter
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
internal fun WeightCard(openWeightEntry: Boolean, onWeightEntryOpened: () -> Unit) {
    val model: WeightViewModel = viewModel(factory = WeightViewModel.factory(LocalContext.current))
    val summary by model.summary.collectAsStateWithLifecycle()
    val action by model.action.collectAsStateWithLifecycle()
    val weightReady = summary is WeightLoad.Ready
    LaunchedEffect(openWeightEntry, weightReady) {
        if (openWeightEntry && weightReady) {
            model.openToday()
            onWeightEntryOpened()
        }
    }
    Card(modifier = Modifier.fillMaxWidth().testTag("weight_card")) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(stringResource(R.string.weight_card_title), style = MaterialTheme.typography.titleLarge)
            when (val state = summary) {
                WeightLoad.Loading -> CircularProgressIndicator()
                WeightLoad.Error -> WeightLoadError(model::retrySummary)
                is WeightLoad.Ready -> {
                    val latest = state.value.latest
                    if (latest == null) {
                        Text(stringResource(R.string.weight_card_empty))
                    } else {
                        Text(
                            stringResource(R.string.weight_value, formatWeightKilograms(latest.weightGrams)),
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            historyDateFormatter.format(latest.measurementDate),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        state.value.changeGrams?.let { change ->
                            Text(
                                stringResource(R.string.weight_change, formatWeightChange(change)),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    WeightSaveButton(state.value.todayEntry != null, model::openToday)
                }
            }
        }
    }
    action?.let { WeightDialog(it, model) }
}

@Composable
internal fun WeightHistoryContent(
    analytics: WeightLoad<WeightAnalyticsState>,
    onPeriodChange: (WeightPeriod) -> Unit,
    onRetryAnalytics: () -> Unit,
) {
    val model: WeightViewModel = viewModel(factory = WeightViewModel.factory(LocalContext.current))
    val state by model.history.collectAsStateWithLifecycle()
    val action by model.action.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var weeklyChart by rememberSaveable { mutableStateOf(false) }
    Column {
        HistoryDateSelector(
            date = state.date,
            today = state.today,
            calendarTag = "weight_history_calendar",
            onSelectDate = model::selectDate,
            onPreviousDay = model::previousDay,
            onNextDay = model::nextDay,
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().testTag("weight_history_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "selected-day") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (val history = state.history) {
                        WeightLoad.Loading -> CircularProgressIndicator()
                        WeightLoad.Error -> WeightLoadError(model::retryHistory)
                        is WeightLoad.Ready -> {
                            val entry = history.value
                            if (entry == null) {
                                Text(stringResource(R.string.weight_history_empty))
                            } else {
                                Text(
                                    stringResource(R.string.weight_value, formatWeightKilograms(entry.weightGrams)),
                                    style = MaterialTheme.typography.headlineSmall,
                                )
                            }
                            WeightSaveButton(entry != null, model::openSelectedDay)
                            if (entry != null) {
                                TextButton(onClick = { model.openDelete(entry) }) {
                                    Text(stringResource(R.string.history_delete_action))
                                }
                            }
                        }
                    }
                }
            }
            when (analytics) {
                WeightLoad.Loading -> item(key = "analytics-loading") { CircularProgressIndicator() }
                WeightLoad.Error -> item(key = "analytics-error") { WeightLoadError(onRetryAnalytics) }
                is WeightLoad.Ready -> {
                    val data = analytics.value
                    item(key = "weight-summary") { WeightSummaryCard(data) }
                    item(key = "weekly-statistics") { WeeklyWeightCard(data.statistics) }
                    item(key = "chart") {
                        WeightChartControls(data.period, weeklyChart, { weeklyChart = it }, onPeriodChange)
                    }
                    item(key = "weight-plot") { WeightChartCard(data, weeklyChart) }
                    if (weeklyChart) {
                        item(key = "weight-weeks") {
                            Text(stringResource(R.string.weight_weeks_title), style = MaterialTheme.typography.titleMedium)
                            if (data.weeks.isEmpty()) Text(stringResource(R.string.weight_measurements_empty))
                        }
                        items(data.weeks, key = { "weight-week-${it.monday}" }) { week ->
                            WeightWeekRow(week)
                        }
                    } else {
                        item(key = "measurements") {
                            Text(
                                stringResource(R.string.weight_measurements_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            if (data.measurements.isEmpty()) {
                                Text(stringResource(R.string.weight_measurements_empty))
                            }
                        }
                        items(data.measurements.asReversed(), key = { it.id }) { entry ->
                            TextButton(
                                onClick = {
                                    model.selectDate(entry.measurementDate)
                                    scope.launch { listState.scrollToItem(0) }
                                },
                                enabled = entry.measurementDate <= state.today,
                                modifier = Modifier.testTag("weight_measurement_${entry.measurementDate}"),
                            ) { Text(weightMeasurementLabel(entry)) }
                        }
                    }
                }
            }
        }
    }
    action?.let { WeightDialog(it, model, today = state.today) }
}

@Composable
private fun WeightSaveButton(editing: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick) {
        Text(stringResource(if (editing) R.string.weight_edit else R.string.weight_add))
    }
}

@Composable
private fun WeightLoadError(onRetry: () -> Unit) {
    Text(stringResource(R.string.weight_load_error), color = MaterialTheme.colorScheme.error)
    TextButton(onClick = onRetry) { Text(stringResource(R.string.history_retry)) }
}

@Composable
private fun WeightDialog(action: WeightAction, model: WeightViewModel, today: LocalDate? = null) {
    val form = action.mutation as? WeightMutation.Save
    val delete = action.mutation as? WeightMutation.Delete
    val canChangeDate = today != null && form?.historyEntry != null
    var calendarOpen by rememberSaveable { mutableStateOf(false) }
    val title = when {
        delete != null -> R.string.weight_delete_confirmation
        form?.entryId != null -> R.string.weight_edit
        else -> R.string.weight_add
    }
    AlertDialog(
        onDismissRequest = model::dismiss,
        properties = DialogProperties(dismissOnBackPress = !action.busy, dismissOnClickOutside = !action.busy),
        title = { Text(stringResource(title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (delete != null) {
                    Text(stringResource(R.string.weight_value, formatWeightKilograms(delete.entry.weightGrams)))
                    Text(historyDateFormatter.format(delete.entry.measurementDate))
                    WeightActionError(action)
                }
                if (form != null) {
                    if (canChangeDate) {
                        Text(stringResource(R.string.weight_measurement_date))
                        OutlinedButton(
                            onClick = { calendarOpen = true },
                            enabled = !action.busy,
                            modifier = Modifier.fillMaxWidth().testTag("weight_edit_date"),
                        ) {
                            Text(historyDateFormatter.format(form.date))
                        }
                    }
                    WeightSaveFields(form, action, model, showDate = !canChangeDate)
                }
            }
        },
        confirmButton = { WeightConfirmButton(action, model) },
        dismissButton = { WeightCancelButton(action, model) },
    )
    if (calendarOpen && !action.busy && today != null && form?.historyEntry != null) {
        HistoryCalendar(
            date = form.date,
            today = today,
            calendarTag = "weight_edit_calendar",
            onDismiss = { calendarOpen = false },
            onConfirm = { date ->
                calendarOpen = false
                model.changeMeasurementDate(date)
            },
        )
    }
}

@Composable
internal fun WeightSaveFields(
    form: WeightMutation.Save,
    action: WeightAction,
    model: WeightViewModel,
    onSaved: () -> Unit = {},
    showDate: Boolean = true,
) {
    if (showDate) Text(historyDateFormatter.format(form.date))
    val movingEntry = form.historyEntry?.takeIf { form.moving }
    OutlinedTextField(
        value = movingEntry?.let { formatWeightKilograms(it.weightGrams) } ?: form.input,
        onValueChange = model::changeInput,
        modifier = Modifier.fillMaxWidth().testTag("weight_input"),
        enabled = !action.busy && !form.moving,
        isError = action.error == R.string.weight_invalid,
        singleLine = true,
        label = { Text(stringResource(R.string.weight_input)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { model.confirm(onSaved) }),
    )
    WeightActionError(action)
}

@Composable
private fun WeightActionError(action: WeightAction) {
    action.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
}

@Composable
internal fun WeightConfirmButton(action: WeightAction, model: WeightViewModel, onSaved: () -> Unit = {}) {
    TextButton(
        onClick = { model.confirm(onSaved) },
        enabled = !action.busy,
        modifier = Modifier.testTag("weight_dialog_confirm"),
    ) {
        Text(stringResource(if (action.mutation is WeightMutation.Save) R.string.weight_save else R.string.history_delete_action))
    }
}

@Composable
internal fun WeightCancelButton(action: WeightAction, model: WeightViewModel) {
    TextButton(onClick = model::dismiss, enabled = !action.busy) {
        Text(stringResource(R.string.weight_cancel))
    }
}
