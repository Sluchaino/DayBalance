package com.example.daybalance.data.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class WeightReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val clockChanged = action == Intent.ACTION_TIME_CHANGED || action == Intent.ACTION_TIMEZONE_CHANGED
        if (action != ACTION_ALARM && action != Intent.ACTION_BOOT_COMPLETED && !clockChanged) return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeout(8_000) {
                    val scheduler = WeightReminderScheduler.getInstance(context)
                    if (action == ACTION_ALARM) scheduler.onAlarm()
                    else scheduler.restore(recalculate = clockChanged)
                }
            } catch (failure: Exception) {
                Log.w(WeightReminderScheduler.TAG, "Could not handle weight reminder: $action", failure)
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        internal const val ACTION_ALARM = "com.example.daybalance.WEIGHT_REMINDER"
    }
}
