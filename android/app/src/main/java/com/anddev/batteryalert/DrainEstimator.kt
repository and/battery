package com.anddev.batteryalert

import kotlin.math.roundToInt

data class DrainEstimate(val level: Int, val minutes: Double, val spike: Int?) {
    val range: String get() {
        if (minutes < 10) return "Under 15 min left"
        val step = when {
            minutes < 60 -> 5
            minutes < 240 -> 15
            else -> 60
        }
        val low = (minutes * 0.8 / step).roundToInt().coerceAtLeast(1)
        val high = (minutes * 1.2 / step).roundToInt().coerceAtLeast(low + 1)
        fun duration(units: Int): String {
            val m = units * step
            return when {
                m < 60 -> "$m min"
                m % 60 == 0 -> "${m / 60} hr"
                else -> "${m / 60} hr ${m % 60} min"
            }
        }
        return "About ${duration(low)} to ${duration(high)} left"
    }

    val notice get() = spike?.let { "Draining ${it}× faster than earlier" }
}

// One instance per unplugged session. All timestamps use elapsedRealtime, including sleep.
class DrainEstimator {
    private data class Interval(val drop: Int, val elapsed: Long, val active: Long) {
        val screenOn = when {
            active >= elapsed * 0.9 -> true
            active <= elapsed * 0.1 -> false
            else -> null
        }
    }

    private val history = mutableListOf<Interval>()
    private var start = 0L
    private var activeSince: Long? = null
    private var activeMs = 0L
    var level = -1
        private set

    fun screenChanged(on: Boolean, now: Long) {
        activeSince?.let { activeMs += now - it }
        activeSince = if (on) now else null
    }

    fun record(percent: Int, on: Boolean, now: Long): DrainEstimate? {
        if (percent == level) return estimate
        screenChanged(on, now)
        val drop = level - percent
        if (drop <= 0 || now <= start) {
            history.clear()
        } else {
            history.add(Interval(drop, now - start, activeMs))
            if (history.size > 15) history.removeAt(0)
        }
        start = now
        level = percent
        activeMs = 0
        estimate = forecast()
        return estimate
    }

    private var estimate: DrainEstimate? = null

    private fun List<Interval>.rate() = sumOf { it.drop }.toDouble() / sumOf { it.elapsed }

    private fun forecast(): DrainEstimate? {
        if (history.size < 3 || level == 0) return null
        val recent = history.takeLast(3)
        val elapsed = recent.sumOf { it.elapsed }
        if (elapsed < 60_000L) return null
        val share = recent.sumOf { it.active }.toDouble() / elapsed
        // Learn from nearly pure intervals. For mixed use, weight rates by time,
        // falling back to the measured recent rate until both modes are known.
        val active = history.filter { it.screenOn == true }.takeLast(3)
        val idle = history.filter { it.screenOn == false }.takeLast(3)
        val rate = if (active.size == 3 && idle.size == 3 && share in 0.1..0.9) {
            active.rate() * share + idle.rate() * (1 - share)
        } else recent.rate()

        // Compare disjoint windows in the same mode so waking up isn't a spike.
        val mode = recent.first().screenOn
        val baseline = history.dropLast(3).filter { it.screenOn == mode }
        val spike = if (mode != null && recent.all { it.screenOn == mode } && baseline.size >= 5) {
            (recent.rate() / baseline.rate()).takeIf { it >= 3 }?.roundToInt()
        } else null
        return DrainEstimate(level, level / rate / 60_000, spike)
    }
}

internal fun shouldSoundLowAlarm(
    level: Int,
    threshold: Int,
    estimate: DrainEstimate?,
    earlyWarning: Boolean,
    powered: Boolean,
    snoozed: Boolean,
    quiet: Boolean,
): Boolean {
    if (powered || snoozed || quiet) return false
    return level <= threshold ||
        (earlyWarning && estimate?.level == level && estimate.minutes <= 120)
}
