package com.anddev.batteryalert

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.anddev.batteryalert.NativeBatteryMonitorService.Companion as Monitor

internal val Context.prefs: SharedPreferences
    get() = getSharedPreferences(Monitor.PREFS_NAME, Context.MODE_PRIVATE)

/** Everything the screens can change. Each call saves the value and applies it at once. */
internal class Alarms(context: Context) {
    private val context = context.applicationContext
    private val prefs = context.prefs

    /** The monitoring value is first saved when setup ends. */
    val needsSetup get() = !prefs.contains(Monitor.KEY_MONITORING_ENABLED)

    fun finishSetup() = setMonitoring(true)

    /** Starts or stops the battery monitor to match the settings, then checks the alarms. */
    fun apply() {
        if (Monitor.enabled(prefs)) Monitor.start(context) else Monitor.stop(context)
        Monitor.recheck(context)
        QuietHoursScheduler.reschedule(context)
    }

    /** During setup nothing should ring yet, so values are only saved. */
    private fun changed() {
        if (!needsSetup) apply()
    }

    fun setMonitoring(on: Boolean) {
        prefs.edit { putBoolean(Monitor.KEY_MONITORING_ENABLED, on) }
        apply()
    }

    fun setFullCharge(on: Boolean) {
        prefs.edit {
            putBoolean(Monitor.KEY_FULL_CHARGE_ALERT_ENABLED, on)
            putBoolean(Monitor.KEY_FULL_CHARGE_USE_ALARM, on)
        }
        changed()
    }

    fun setThreshold(level: Int) {
        prefs.edit { putInt(Monitor.KEY_THRESHOLD, level) }
        changed()
    }

    fun setTarget(level: Int) {
        val goal = chargeTarget(level)
        if (goal == FullChargeNotifier.target(prefs)) return
        FullChargeNotifier.cancel(context)
        prefs.edit { putInt(FullChargeNotifier.TARGET, goal) }
        changed()
    }

    fun setQuietHours(start: Int, end: Int) {
        prefs.edit {
            putInt(Monitor.KEY_QUIET_START, start)
            putInt(Monitor.KEY_QUIET_END, end)
        }
        changed()
    }

    fun setOption(key: String, on: Boolean) {
        prefs.edit { putBoolean(key, on) }
        changed()
    }

    fun snoozeAll(minutes: Int) = pauseUntil(System.currentTimeMillis() + minutes * 60_000L, minutes)

    /** Adds minutes to a running snooze, up to 24 hours from now. */
    fun extendSnooze(minutes: Int) {
        val now = System.currentTimeMillis()
        val current = Monitor.pausedUntil(prefs)
        if (current <= now) return
        val length = prefs.getInt(Monitor.KEY_PAUSE_MINUTES, 0)
        pauseUntil(
            minOf(current + minutes * 60_000L, now + MAX_SNOOZE_MS),
            if (length > 0) length + minutes else 0,
        )
    }

    private fun pauseUntil(until: Long, minutes: Int) {
        prefs.edit {
            putLong(Monitor.KEY_PAUSE_UNTIL, until)
            putInt(Monitor.KEY_PAUSE_MINUTES, minutes)
        }
        Wakeups.at(context, Wakeups.PAUSE, until)
        Monitor.recheck(context)
    }

    fun resumeAll() {
        prefs.edit {
            remove(Monitor.KEY_PAUSE_UNTIL)
            remove(Monitor.KEY_PAUSE_MINUTES)
        }
        Wakeups.cancel(context, Wakeups.PAUSE)
        Monitor.recheck(context)
    }

    /** Snoozes a ringing alarm. 0 dismisses a charge alarm, or snoozes for the usual time. */
    fun respond(full: Boolean, minutes: Int = 0) = NativeAlarmService.respond(context, full, minutes)

    companion object {
        const val MAX_SNOOZE_MS = 1440 * 60_000L
    }
}
