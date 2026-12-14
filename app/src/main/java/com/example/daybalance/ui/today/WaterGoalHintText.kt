package com.example.daybalance.ui.today

import android.content.res.Resources
import com.example.daybalance.R
import com.example.daybalance.domain.water.WaterGoalHint

/**
 * Russian plural category for a non-negative integer count. The app has a Russian
 * interface regardless of the system locale, so the form is selected explicitly
 * instead of relying on Android's locale-dependent quantity rules.
 */
enum class RussianPluralForm {
    ONE,
    FEW,
    MANY,
}

fun russianPluralForm(count: Long): RussianPluralForm {
    val lastTwoDigits = count % 100
    val lastDigit = count % 10
    return when {
        lastDigit == 1L && lastTwoDigits != 11L -> RussianPluralForm.ONE
        lastDigit in 2L..4L && lastTwoDigits !in 12L..14L -> RussianPluralForm.FEW
        else -> RussianPluralForm.MANY
    }
}

fun formatWaterStreakDays(resources: Resources, count: Long): String =
    resources.getString(
        when (russianPluralForm(count)) {
            RussianPluralForm.ONE -> R.string.water_streak_days_one
            RussianPluralForm.FEW -> R.string.water_streak_days_few
            RussianPluralForm.MANY -> R.string.water_streak_days_many
        },
        count,
    )

internal fun waterGlassQuantityRes(count: Long): Int = when (russianPluralForm(count)) {
    RussianPluralForm.ONE -> R.string.water_goal_hint_glasses_one
    RussianPluralForm.FEW -> R.string.water_goal_hint_glasses_few
    RussianPluralForm.MANY -> R.string.water_goal_hint_glasses_many
}

internal fun waterSipQuantityRes(count: Long): Int = when (russianPluralForm(count)) {
    RussianPluralForm.ONE -> R.string.water_goal_hint_sips_one
    RussianPluralForm.FEW -> R.string.water_goal_hint_sips_few
    RussianPluralForm.MANY -> R.string.water_goal_hint_sips_many
}

/**
 * Builds the user-visible hint and omits a zero part completely. Returns `null`
 * when there is nothing to show.
 */
fun formatWaterGoalHint(resources: Resources, hint: WaterGoalHint): String? {
    val glassesText = if (hint.glasses > 0L) {
        resources.getString(waterGlassQuantityRes(hint.glasses), hint.glasses)
    } else {
        null
    }
    val sipsText = if (hint.sips > 0L) {
        resources.getString(waterSipQuantityRes(hint.sips), hint.sips)
    } else {
        null
    }

    return when {
        glassesText != null && sipsText != null ->
            resources.getString(R.string.water_goal_hint_both, glassesText, sipsText)
        glassesText != null ->
            resources.getString(R.string.water_goal_hint_single, glassesText)
        sipsText != null ->
            resources.getString(R.string.water_goal_hint_single, sipsText)
        else -> null
    }
}
