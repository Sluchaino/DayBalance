package com.example.daybalance.data.preferences

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.daybalance.domain.time.AccountingDayRule
import com.example.daybalance.domain.time.AccountingDays
import com.example.daybalance.domain.time.entryTimeFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private val DAY_START_TIME = stringPreferencesKey("dayStartTime")
private val DAY_RULES = stringPreferencesKey("accounting_day_rules")
private val PENDING_RULE = stringPreferencesKey("accounting_day_pending_rule")
private val LATEST_OPENED_START = longPreferencesKey("accounting_day_latest_opened_start")

internal fun Preferences.accountingDays(): AccountingDays {
    val pending = this[PENDING_RULE]
    val lines = this[DAY_RULES]?.takeIf(String::isNotEmpty)?.lines().orEmpty()
    val latestOpenedStart = this[LATEST_OPENED_START]?.let(Instant::ofEpochMilli)
    val time = this[DAY_START_TIME]?.let { LocalTime.parse(it, entryTimeFormat) }
    require(lines.isNotEmpty() || (time == null && pending == null && latestOpenedStart == null)) {
        "Accounting day rules are missing"
    }
    require(lines.isEmpty() || time != null) { "Accounting day start time is missing" }
    return AccountingDays(
        rules = lines.mapIndexed { index, line ->
            decodeRule(line, time.takeIf { index == lines.lastIndex && pending == null })
        },
        pending = pending?.let { decodeRule(it.substringAfter(' '), time) },
        pendingZoneChange = pending?.startsWith("zone ") == true,
        latestOpenedStart = latestOpenedStart,
    )
}

internal fun MutablePreferences.saveAccountingDays(days: AccountingDays) {
    this[DAY_START_TIME] = entryTimeFormat.format(days.dayStartTime)
    this[DAY_RULES] = days.rules.mapIndexed { index, rule ->
        encodeRule(rule, includeTime = index != days.rules.lastIndex || days.pending != null)
    }.joinToString("\n")
    val latestStart = days.latestOpenedStart
    if (latestStart == null) remove(LATEST_OPENED_START)
    else this[LATEST_OPENED_START] = latestStart.toEpochMilli()
    val pending = days.pending
    if (pending == null) {
        remove(PENDING_RULE)
    } else {
        val reason = if (days.pendingZoneChange) "zone" else "time"
        this[PENDING_RULE] = "$reason ${encodeRule(pending, includeTime = false)}"
    }
}

private fun encodeRule(rule: AccountingDayRule, includeTime: Boolean): String =
    listOfNotNull(
        rule.firstDate.toString(),
        rule.boundaryDate.toString(),
        rule.zone.id,
        rule.start.toString(),
        entryTimeFormat.format(rule.time).takeIf { includeTime },
    ).joinToString(" ")

private fun decodeRule(line: String, selectedTime: LocalTime?): AccountingDayRule {
    val fields = line.split(' ')
    return AccountingDayRule(
        firstDate = LocalDate.parse(fields[0]),
        boundaryDate = LocalDate.parse(fields[1]),
        time = selectedTime ?: LocalTime.parse(fields[4], entryTimeFormat),
        zone = ZoneId.of(fields[2]),
        start = Instant.parse(fields[3]),
    )
}
