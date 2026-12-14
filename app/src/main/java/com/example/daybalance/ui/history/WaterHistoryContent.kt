package com.example.daybalance.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.daybalance.R
import com.example.daybalance.domain.model.WaterEntry
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.time.entryTimeFormat
import com.example.daybalance.ui.today.waterGlassQuantityRes
import com.example.daybalance.ui.today.waterSipQuantityRes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun WaterHistoryContent(
    state: HistoryUiState<WaterHistory>,
    onSelectDate: (LocalDate) -> Unit,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onRetry: () -> Unit,
    onAddWater: () -> Unit,
    onEditWater: (WaterEntry) -> Unit,
    onDeleteWater: (WaterEntry) -> Unit,
    fromChart: Boolean = false,
    canWrite: Boolean,
) {
    Column(modifier = Modifier.fillMaxSize().testTag("water_history")) {
        if (state.hasDay) HistoryDateSelector(
            date = state.date,
            today = state.today,
            calendarTag = "water_history_calendar",
            onSelectDate = onSelectDate,
            onPreviousDay = onPreviousDay,
            onNextDay = onNextDay,
            enabled = canWrite,
        )

        key(state.date) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("water_history_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            ) {
                when (val history = state.history) {
                    WaterHistory.Loading -> item {
                        CircularProgressIndicator(modifier = Modifier.padding(vertical = 12.dp))
                    }
                    WaterHistory.Error -> item {
                        Text(stringResource(R.string.history_load_error))
                        TextButton(onClick = onRetry) { Text(stringResource(R.string.history_retry)) }
                    }
                    is WaterHistory.Loaded -> {
                        item {
                            if (fromChart && state.date == state.today) {
                                Text(stringResource(R.string.statistics_today_incomplete))
                            }
                            WaterHistorySummary(history, onAddWater, fromChart, canWrite)
                        }
                        if (history.entries.isEmpty()) {
                            item { Text(stringResource(R.string.history_empty)) }
                        } else {
                            item {
                                EntryRow(
                                    time = stringResource(R.string.history_entry_time),
                                    quantity = stringResource(R.string.history_entry_quantity),
                                    volume = stringResource(R.string.history_entry_volume),
                                    heading = true,
                                )
                            }
                            items(history.entries, key = WaterEntry::id) { entry ->
                                WaterHistoryEntry(entry, onEditWater, onDeleteWater, canWrite)
                            }
                        }
                    }
                }
            }
        }
    }

}

@Composable
private fun WaterHistorySummary(
    history: WaterHistory.Loaded,
    onAddWater: () -> Unit,
    fromChart: Boolean,
    canWrite: Boolean,
) {
    Column(
        modifier = Modifier.padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val progress = history.progress
        val volume = if (progress == null) {
            stringResource(R.string.water_today_volume, history.totalMl)
        } else {
            stringResource(R.string.water_progress_volume, history.totalMl, progress.goalMl)
        }
        if (fromChart && history.entries.isEmpty()) {
            progress?.let { Text(stringResource(R.string.statistics_water_selected_goal, it.goalMl)) }
        } else {
            Text(
                stringResource(R.string.history_consumed, volume),
                style = MaterialTheme.typography.titleLarge,
            )
            if (progress != null) {
                Text(stringResource(R.string.history_percentage, progress.percentage))
                Text(stringResource(R.string.history_remaining, progress.remainingMl))
            }
        }
        Button(onClick = onAddWater, enabled = canWrite) { Text(stringResource(R.string.water_dialog_title)) }
    }
}

@Composable
private fun WaterHistoryEntry(
    entry: WaterEntry,
    onEdit: (WaterEntry) -> Unit,
    onDelete: (WaterEntry) -> Unit,
    canWrite: Boolean,
) {
    val quantity = when (entry.inputType) {
        WaterInputType.ML -> stringResource(R.string.water_input_type_ml)
        WaterInputType.GLASS -> stringResource(waterGlassQuantityRes(entry.quantity), entry.quantity)
        WaterInputType.SIP -> stringResource(waterSipQuantityRes(entry.quantity), entry.quantity)
    }
    val time = entryTimeFormat.format(Instant.ofEpochMilli(entry.occurredAt).atZone(ZoneId.of(entry.zoneId)))
    EntryRow(
        time = time,
        quantity = quantity,
        volume = stringResource(R.string.water_today_volume, entry.totalVolumeMl),
    ) {
        var menuOpen by remember { mutableStateOf(false) }
        Box {
            IconButton(
                onClick = { menuOpen = true },
                modifier = Modifier.testTag("water_entry_actions_${entry.id}"),
            ) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.history_entry_actions, time))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.history_edit_action)) },
                    enabled = canWrite,
                    onClick = {
                        menuOpen = false
                        onEdit(entry)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.history_delete_action)) },
                    onClick = {
                        menuOpen = false
                        onDelete(entry)
                    },
                )
            }
        }
    }
}

@Composable
private fun EntryRow(
    time: String,
    quantity: String,
    volume: String,
    heading: Boolean = false,
    actions: (@Composable () -> Unit)? = null,
) {
    val style = if (heading) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = if (heading) 10.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(time, modifier = Modifier.weight(1f), style = style)
        Text(quantity, modifier = Modifier.weight(1.9f), style = style)
        Text(volume, modifier = Modifier.weight(1.5f), style = style, textAlign = TextAlign.End)
        if (actions == null) Spacer(Modifier.width(48.dp)) else actions()
    }
    HorizontalDivider()
}
