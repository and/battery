package com.anddev.batteryalert.ui

import java.util.Calendar
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** Minutes after midnight as "07:05". */
internal fun clock(minutes: Int) = "%02d:%02d".format(java.util.Locale.ROOT, minutes / 60, minutes % 60)

/** A moment as local "07:05". */
internal fun clockAt(ms: Long): String {
    val time = Calendar.getInstance().apply { timeInMillis = ms }
    return clock(time.get(Calendar.HOUR_OF_DAY) * 60 + time.get(Calendar.MINUTE))
}

/** "1 hr 5 min", "2 hr", "14 min": time left, in whole minutes, rounded up. */
internal fun timeLeft(ms: Long): String {
    val minutes = max(1, ceil(ms / 60_000.0).toInt())
    return listOfNotNull(
        (minutes / 60).takeIf { it > 0 }?.let { "$it hr" },
        (minutes % 60).takeIf { it > 0 }?.let { "$it min" },
    ).joinToString(" ")
}

/** The nearest level the handle can stop at. */
internal fun snapLevel(value: Float, charge: Boolean): Int =
    if (charge) ((value / 5).roundToInt() * 5).coerceIn(60, 100) else value.roundToInt().coerceIn(5, 50)

/**
 * How red the big battery number is, 0 to 1. It starts 15 points above the low
 * battery level and is fully red at 5% and below.
 */
internal fun redness(level: Int, threshold: Int): Float {
    val start = threshold + 15
    return ((start - level) / (start - 5f)).coerceIn(0f, 1f)
}

/** The words on the home screen. */
internal data class HomeText(
    val headline: String,
    val detail: String,
    /** The battery life estimate, or why there is none. */
    val remaining: String,
    /** The only battery line on the snoozed page. */
    val batteryLine: String,
)

internal fun homeText(s: AlarmState, b: Battery, clockAt: (Long) -> String = ::clockAt): HomeText {
    val goal = if (s.fullOn) s.target else 100
    val eta = b.chargeMinutes?.takeIf { b.level < goal }
        ?.let { max(1, (it * (goal - b.level) / (100 - b.level)).roundToInt()) }
    val etaText = if (b.charging && eta != null) "$goal% in about $eta min" else null
    val remaining = when {
        // While plugged in, the estimate reads "About 18 hr to 27 hr on battery".
        s.range != null -> if (b.charging) s.range.replace(Regex(" left$"), " on battery") else s.range
        !s.lowOn && !s.fullOn -> "Turn on monitoring to estimate battery life"
        b.charging -> "Battery life will be estimated after you unplug"
        else -> "Estimating battery life from recent use…"
    }
    val chargeSnoozed = b.charging && s.fullSnoozedUntil > 0
    val headline = when {
        s.fullRinging -> "Unplug it"
        s.lowRinging -> "Plug in\nnow"
        s.lowSnoozedUntil > 0 || chargeSnoozed -> "Snoozed"
        s.quietNow -> "Quiet until ${clock(s.quietEnd)}"
        b.charging && b.level >= goal -> if (b.full) "Fully charged" else "Ready to unplug"
        else -> etaText ?: remaining
    }
    val detail = when {
        s.fullRinging -> "Reached ${s.target}% at ${clockAt(s.fullReachedAt)}."
        s.lowRinging -> "The alarm stops as soon as you connect the charger."
        s.lowSnoozedUntil > 0 -> "Rings again at ${clockAt(s.lowSnoozedUntil)} unless you plug in."
        chargeSnoozed -> "Rings again at ${clockAt(s.fullSnoozedUntil)} unless you unplug."
        s.quietNow -> "Alarms are silent until then."
        b.charging -> if (headline == remaining) "Charging" else ""
        s.previousEstimate -> "Based on previous use"
        else -> "On battery"
    }
    return HomeText(headline, detail, remaining, etaText ?: remaining)
}

// The sleep column runs from noon to noon.

internal fun fromNoon(minutes: Int) = (minutes + 720) % 1440

/**
 * Where a sleep handle lands, in minutes after midnight, or null when it would come
 * within 90 minutes of the other handle. Handles that are already closer may move apart.
 */
internal fun moveTime(position: Int, other: Int, current: Int? = null): Int? {
    val next = fromNoon(((position + 1440) / 15f).roundToInt() * 15)
    fun gap(a: Int) = abs(a - other).let { minOf(it, 1440 - it) }
    return next.takeIf { gap(next) >= 90 || (current != null && gap(current) < 90 && gap(next) > gap(current)) }
}

/** Quiet hours as pieces of the noon-to-noon column. */
internal fun quietSpans(start: Int, end: Int): List<IntRange> {
    if (start == end) return emptyList()
    val from = fromNoon(start)
    val to = fromNoon(end)
    return if (from < to) listOf(from..to) else listOf(0..to, from..1440)
}

/** Setup pages: 3 asks for notifications and 4 for background use, when still needed. */
internal fun setupSteps(notifications: Boolean, exempt: Boolean): List<Int> =
    listOfNotNull(0, 1, 2, if (notifications) null else 3, if (exempt) null else 4)
