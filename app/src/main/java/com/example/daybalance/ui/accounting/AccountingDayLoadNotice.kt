package com.example.daybalance.ui.accounting

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.daybalance.R

@Composable
internal fun AccountingDayLoadNotice(load: AccountingDayLoad, onRetry: () -> Unit) {
    if (load.canWrite) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (load.status == AccountingDayLoadStatus.LOADING) {
            Text(stringResource(R.string.accounting_day_loading))
            LinearProgressIndicator(Modifier.fillMaxWidth().testTag("accounting_day_loading"))
        } else {
            Text(
                stringResource(R.string.accounting_day_load_failed),
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (load.last != null) Text(stringResource(R.string.accounting_day_data_stale))
        if (load.status == AccountingDayLoadStatus.ERROR) {
            TextButton(onClick = onRetry, modifier = Modifier.testTag("accounting_day_retry")) {
                Text(stringResource(R.string.history_retry))
            }
        }
    }
}
