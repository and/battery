package com.anddev.batteryalert

internal fun chargeTarget(level: Int): Int = ((level.coerceIn(60, 100) + 2) / 5) * 5

/** "30 minutes", "1 hour", "2 hours". */
internal fun durationLabel(minutes: Int): String = when {
    minutes % 60 != 0 -> "$minutes minutes"
    minutes == 60 -> "1 hour"
    else -> "${minutes / 60} hours"
}

/** Snooze lengths offered on a ringing alarm, in minutes. */
internal val SNOOZE_CHOICES = listOf(5, 10, 15, 30, 60)

/** What the main Snooze button waits, in minutes. */
internal const val USUAL_SNOOZE = 5

/** "5 min", "1 hour". */
internal fun snoozeLabel(minutes: Int): String =
    if (minutes % 60 == 0) durationLabel(minutes) else "$minutes min"

/** Joins short messages into one line: "About 5 hr left, until around 9 PM". */
internal fun phrases(vararg parts: String?): String = parts.filterNotNull().filter { it.isNotEmpty() }
    .mapIndexed { i, part -> if (i == 0) part else part.replaceFirstChar { it.lowercase() } }
    .joinToString(", ")

internal enum class ResumeAction { NONE, ARM, DISARM, ENABLE }

/**
 * A low battery alarm that was switched off turns itself back on once the battery
 * climbs past [above]. It first has to be at or under that level ("armed"), so
 * switching the alarm off on a well-charged phone does not undo itself at once.
 */
internal fun resumeAction(
    monitoring: Boolean, auto: Boolean, armed: Boolean, level: Int, above: Int = 50,
): ResumeAction = when {
    monitoring || !auto -> if (armed) ResumeAction.DISARM else ResumeAction.NONE
    level <= above -> if (armed) ResumeAction.NONE else ResumeAction.ARM
    armed -> ResumeAction.ENABLE
    else -> ResumeAction.NONE
}

internal enum class ChargeAction { RESET, RING, QUIET, WAIT }

internal fun chargeAction(
    enabled: Boolean, plugged: Boolean, level: Int, target: Int,
    notified: Boolean, ringing: Boolean, quiet: Boolean, snoozeEnded: Boolean = false,
): ChargeAction = when {
    !enabled || !plugged -> ChargeAction.RESET
    notified && !ringing && !snoozeEnded -> ChargeAction.WAIT
    level < target -> ChargeAction.WAIT
    quiet -> ChargeAction.QUIET
    else -> ChargeAction.RING
}
