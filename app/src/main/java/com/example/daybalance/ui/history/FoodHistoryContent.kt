package com.example.daybalance.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.daybalance.R
import com.example.daybalance.domain.model.FoodEvent
import com.example.daybalance.domain.model.FoodEventType
import com.example.daybalance.domain.statistics.FoodHistoryEntry
import com.example.daybalance.domain.time.entryTimeFormat

@Composable
internal fun FoodHistoryContent(
    state: HistoryUiState<FoodHistory>,
    viewModel: FoodHistoryViewModel,
    fromChart: Boolean = false,
    canWrite: Boolean,
) {
    Column(Modifier.fillMaxSize().testTag("food_history")) {
        if (state.hasDay) HistoryDateSelector(
            date = state.date,
            today = state.today,
            calendarTag = "food_history_calendar",
            onSelectDate = viewModel::selectDate,
            onPreviousDay = viewModel::previousDay,
            onNextDay = viewModel::nextDay,
            enabled = canWrite,
        )
        if (state.history is FoodHistory.Loaded) {
            Button(
                onClick = viewModel::addEvent,
                enabled = canWrite,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
            ) { Text(stringResource(R.string.food_history_add)) }
        }
        key(state.date) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("food_history_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            ) {
                when (val history = state.history) {
                    FoodHistory.Loading -> item { CircularProgressIndicator() }
                    FoodHistory.Error -> item {
                        Text(stringResource(R.string.food_history_load_error))
                        TextButton(onClick = viewModel::retry) { Text(stringResource(R.string.history_retry)) }
                    }
                    is FoodHistory.Loaded -> {
                        if (fromChart) {
                            item {
                                if (state.date == state.today) Text(stringResource(R.string.statistics_today_incomplete))
                                Text(stringResource(R.string.statistics_food_main, history.mainCount))
                                Text(stringResource(R.string.statistics_food_snack, history.snackCount))
                            }
                        }
                        if (history.entries.isEmpty()) {
                            item { Text(stringResource(R.string.food_history_empty)) }
                        }
                        items(history.entries, key = { it.event.id }) { entry ->
                            FoodHistoryRow(entry, viewModel::editEvent, viewModel::deleteEvent, canWrite)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FoodHistoryRow(
    entry: FoodHistoryEntry,
    onEdit: (FoodEvent) -> Unit,
    onDelete: (FoodEvent) -> Unit,
    canWrite: Boolean,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val event = entry.event
    val time = entryTimeFormat.format(event.localTime)
    val type = stringResource(event.eventType.label)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(stringResource(R.string.food_event_label, time, type), style = MaterialTheme.typography.bodyLarge)
            entry.intervalSincePreviousMain?.let { interval ->
                val minutes = interval.toMinutes()
                Text(
                    stringResource(R.string.food_history_interval, minutes / 60, minutes % 60),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("food_event_actions_${event.id}")) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.food_history_actions, time, type))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.history_edit_action)) },
                    enabled = canWrite,
                    onClick = {
                        menuOpen = false
                        onEdit(event)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.history_delete_action)) },
                    onClick = {
                        menuOpen = false
                        onDelete(event)
                    },
                )
            }
        }
    }
    HorizontalDivider()
}

@Composable
internal fun FoodHistoryDialog(action: FoodHistoryAction, viewModel: FoodHistoryViewModel) {
    val form = action.mutation as? FoodHistoryMutation.Save
    val title = when {
        form == null -> R.string.food_history_delete_confirmation
        form.original == null -> R.string.food_history_add
        else -> R.string.food_history_edit
    }
    AlertDialog(
        onDismissRequest = viewModel::dismissAction,
        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(0.9f),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(stringResource(title)) },
        text = when {
            form != null -> {
                {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (form.original == null) {
                            Text(historyDateFormatter.format(form.date))
                        } else {
                            val history by viewModel.uiState.collectAsStateWithLifecycle()
                            HistoryDateSelector(
                                date = form.date,
                                today = history.today,
                                calendarTag = "food_entry_calendar",
                                onSelectDate = viewModel::changeEntryDate,
                                onPreviousDay = { viewModel.changeEntryDate(form.date.minusDays(1)) },
                                onNextDay = { viewModel.changeEntryDate(form.date.plusDays(1)) },
                                enabled = !action.busy,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FoodEventType.entries.forEach { type ->
                                FilterChip(
                                    selected = type == form.type,
                                    onClick = { viewModel.changeType(type) },
                                    label = { Text(stringResource(type.label)) },
                                    enabled = !action.busy,
                                )
                            }
                        }
                        OutlinedTextField(
                            value = form.time,
                            onValueChange = viewModel::changeTime,
                            label = { Text(stringResource(R.string.history_time_label)) },
                            enabled = !action.busy,
                            singleLine = true,
                            isError = action.error == R.string.history_invalid_time ||
                                action.error == R.string.food_history_future_time,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { viewModel.confirmAction() }),
                            modifier = Modifier.fillMaxWidth().testTag("food_history_time"),
                        )
                        action.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            else -> action.error?.let { error ->
                { Text(stringResource(error), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = viewModel::confirmAction, enabled = !action.busy) {
                Text(stringResource(if (form == null) R.string.history_delete_action else R.string.food_history_save))
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::dismissAction, enabled = !action.busy) {
                Text(stringResource(R.string.water_dialog_cancel))
            }
        },
    )
}

private val FoodEventType.label: Int
    get() = when (this) {
        FoodEventType.MAIN -> R.string.food_type_main
        FoodEventType.SNACK -> R.string.food_type_snack
    }
