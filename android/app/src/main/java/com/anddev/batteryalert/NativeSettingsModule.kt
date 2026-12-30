package com.anddev.batteryalert

import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod

class NativeSettingsModule(reactContext: ReactApplicationContext) :
    ReactContextBaseJavaModule(reactContext) {

    override fun getName() = "NativeSettings"

    @ReactMethod
    fun hasSavedSettings(promise: Promise) {
        promise.resolve(prefs().contains(NativeBatteryMonitorService.KEY_MONITORING_ENABLED))
    }

    @ReactMethod
    fun dischargeMinutes(promise: Promise) {
        val minutes = if (android.os.Build.VERSION.SDK_INT >= 31) {
            reactApplicationContext.getSystemService(android.os.PowerManager::class.java)
                .batteryDischargePrediction?.toMinutes()
        } else null
        promise.resolve(minutes?.takeIf { it > 0 }?.toDouble())
    }

    @ReactMethod
    fun getBatteryForecast(level: Int, useLive: Boolean, promise: Promise) {
        val live = NativeBatteryMonitorService.forecast?.takeIf {
            useLive && it.estimate.level == level
        }
        val rate = prefs().getFloat(NativeBatteryMonitorService.KEY_MINUTES_PER_PERCENT, 0f)
        val estimate = live?.estimate ?: if (rate > 0 && level in 1..100) {
            DrainEstimate(level, rate.toDouble() * level, null)
        } else null
        promise.resolve(estimate?.let {
            com.facebook.react.bridge.Arguments.createMap().apply {
                putInt("level", it.level)
                putString("range", it.range)
                putString("until", live?.until)
                putString("notice", it.notice)
                putBoolean("previous", live == null)
            }
        })
    }

    @ReactMethod
    fun getEarlyWarning(promise: Promise) {
        promise.resolve(prefs().getBoolean(NativeBatteryMonitorService.KEY_EARLY_WARNING, false))
    }

    @ReactMethod
    fun setEarlyWarning(enabled: Boolean) {
        prefs().edit().putBoolean(NativeBatteryMonitorService.KEY_EARLY_WARNING, enabled).apply()
        NativeBatteryMonitorService.recheck(reactApplicationContext)
    }

    @ReactMethod
    fun setThreshold(threshold: Int) {
        prefs().edit().putInt(NativeBatteryMonitorService.KEY_THRESHOLD, threshold).apply()
        NativeBatteryMonitorService.recheck(reactApplicationContext)
    }

    /** Null until a value is saved. The alarm can turn itself back on, so JS reads it here. */
    @ReactMethod
    fun getMonitoringEnabled(promise: Promise) {
        val prefs = prefs()
        promise.resolve(
            if (prefs.contains(NativeBatteryMonitorService.KEY_MONITORING_ENABLED))
                prefs.getBoolean(NativeBatteryMonitorService.KEY_MONITORING_ENABLED, true)
            else null
        )
    }

    /** The values shown on the settings page. */
    @ReactMethod
    fun getOptions(promise: Promise) {
        val prefs = prefs()
        promise.resolve(com.facebook.react.bridge.Arguments.createMap().apply {
            putBoolean("autoResume", prefs.getBoolean(NativeBatteryMonitorService.KEY_AUTO_RESUME, true))
            putBoolean("earlyWarning", prefs.getBoolean(NativeBatteryMonitorService.KEY_EARLY_WARNING, false))
            putBoolean("lockScreen", prefs.getBoolean(NativeBatteryMonitorService.KEY_LOCK_SCREEN, true))
        })
    }

    @ReactMethod
    fun setOption(name: String, enabled: Boolean) {
        val key = when (name) {
            "autoResume" -> NativeBatteryMonitorService.KEY_AUTO_RESUME
            "quietHours" -> NativeBatteryMonitorService.KEY_QUIET_ENABLED
            "earlyWarning" -> NativeBatteryMonitorService.KEY_EARLY_WARNING
            "lockScreen" -> NativeBatteryMonitorService.KEY_LOCK_SCREEN
            else -> return
        }
        prefs().edit().putBoolean(key, enabled).apply()
        reconcile()
        if (name == "quietHours") QuietHoursScheduler.reschedule(reactApplicationContext)
    }

    @ReactMethod
    fun setMonitoringEnabled(enabled: Boolean) {
        prefs().edit().putBoolean(NativeBatteryMonitorService.KEY_MONITORING_ENABLED, enabled).apply()
        reconcile()
    }

    private fun reconcile() {
        val context = reactApplicationContext
        if (NativeBatteryMonitorService.enabled(prefs())) NativeBatteryMonitorService.start(context)
        else NativeBatteryMonitorService.stop(context)
        NativeBatteryMonitorService.recheck(context)
    }

    @ReactMethod
    fun setFullChargeAlertEnabled(enabled: Boolean) {
        prefs().edit()
            .putBoolean(NativeBatteryMonitorService.KEY_FULL_CHARGE_ALERT_ENABLED, enabled)
            .putBoolean(NativeBatteryMonitorService.KEY_FULL_CHARGE_USE_ALARM, enabled)
            .apply()
        reconcile()
    }

    @ReactMethod
    fun pickLevel(charge: Boolean, current: Int, promise: Promise) {
        val levels = if (charge) (60..100 step 5).toList() else (5..50).toList()
        choose(if (charge) "Full charge alarm" else "Low battery", levels, levels.map { "$it%" }, current, promise)
    }

    @ReactMethod
    fun pauseAlarms(minutes: Int) {
        val length = minutes.coerceIn(1, 7 * 1440)
        val until = System.currentTimeMillis() + length * 60_000L
        prefs().edit().putLong(NativeBatteryMonitorService.KEY_PAUSE_UNTIL, until)
            .putInt(NativeBatteryMonitorService.KEY_PAUSE_MINUTES, length).apply()
        Wakeups.at(reactApplicationContext, Wakeups.PAUSE, until)
        NativeBatteryMonitorService.recheck(reactApplicationContext)
    }

    /** Adds minutes to a running snooze, up to 24 hours from now. */
    @ReactMethod
    fun extendPause(minutes: Int) {
        val now = System.currentTimeMillis()
        val current = NativeBatteryMonitorService.pausedUntil(prefs())
        if (current <= now || minutes <= 0) return
        val until = minOf(current + minutes * 60_000L, now + 1440 * 60_000L)
        val length = prefs().getInt(NativeBatteryMonitorService.KEY_PAUSE_MINUTES, 0)
        prefs().edit().putLong(NativeBatteryMonitorService.KEY_PAUSE_UNTIL, until)
            .putInt(NativeBatteryMonitorService.KEY_PAUSE_MINUTES, if (length > 0) length + minutes else 0).apply()
        Wakeups.at(reactApplicationContext, Wakeups.PAUSE, until)
        NativeBatteryMonitorService.recheck(reactApplicationContext)
    }

    @ReactMethod
    fun resumeAlarms() {
        prefs().edit().remove(NativeBatteryMonitorService.KEY_PAUSE_UNTIL)
            .remove(NativeBatteryMonitorService.KEY_PAUSE_MINUTES).apply()
        Wakeups.cancel(reactApplicationContext, Wakeups.PAUSE)
        NativeBatteryMonitorService.recheck(reactApplicationContext)
    }

    private fun choose(title: String, values: List<Int>, names: List<String>, current: Int?, promise: Promise) {
        val activity = reactApplicationContext.currentActivity ?: return promise.resolve(null)
        activity.runOnUiThread {
            if (activity.isFinishing || activity.isDestroyed) {
                promise.resolve(null)
                return@runOnUiThread
            }
            var settled = false
            fun settle(value: Int?) {
                if (settled) return
                settled = true
                promise.resolve(value)
            }
            val levels = values
            val labels = names.toTypedArray()
            android.app.AlertDialog.Builder(activity)
                .setTitle(title)
                .setSingleChoiceItems(labels, levels.indexOf(current)) { dialog, index ->
                    settle(levels[index])
                    dialog.dismiss()
                }
                .setNegativeButton("Cancel") { _, _ -> settle(null) }
                .setOnCancelListener { settle(null) }
                .setOnDismissListener { settle(null) }
                .show()
        }
    }

    @ReactMethod
    fun getChargeTarget(promise: Promise) {
        promise.resolve(FullChargeNotifier.target(prefs()))
    }

    @ReactMethod
    fun setChargeTarget(percent: Int) {
        val goal = chargeTarget(percent)
        if (goal == FullChargeNotifier.target(prefs())) return
        FullChargeNotifier.cancel(reactApplicationContext)
        prefs().edit().putInt(FullChargeNotifier.TARGET, goal).apply()
        NativeBatteryMonitorService.recheck(reactApplicationContext)
    }

    @ReactMethod
    fun chargeMinutes(promise: Promise) {
        val manager = reactApplicationContext.getSystemService(android.os.BatteryManager::class.java)
        val time = if (android.os.Build.VERSION.SDK_INT >= 28) manager.computeChargeTimeRemaining() else -1L
        promise.resolve(if (time > 0) time / 60000.0 else null)
    }

    @ReactMethod
    fun alarmDetails(promise: Promise) {
        val prefs = prefs()
        promise.resolve(com.facebook.react.bridge.Arguments.createMap().apply {
            putBoolean("quiet", QuietHours.isInQuietHours(prefs))
            if (prefs.contains(NativeBatteryMonitorService.KEY_MONITORING_ENABLED)) {
                putBoolean("monitoring", prefs.getBoolean(NativeBatteryMonitorService.KEY_MONITORING_ENABLED, true))
            }
            putBoolean("autoResume", prefs.getBoolean(NativeBatteryMonitorService.KEY_AUTO_RESUME, true))
            putBoolean("quietHours", prefs.getBoolean(NativeBatteryMonitorService.KEY_QUIET_ENABLED, true))
            putInt("pauseMinutes", prefs.getInt(NativeBatteryMonitorService.KEY_PAUSE_MINUTES, 0))
            putDouble("paused", NativeBatteryMonitorService.pausedUntil(prefs).toDouble())
            putInt("offset", java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000)
            putBoolean("full", prefs.getBoolean(NativeBatteryMonitorService.KEY_FULL_CHARGE_ALARM_ACTIVE, false))
            putDouble("reached", prefs.getLong(NativeBatteryMonitorService.KEY_FULL_CHARGE_REACHED_AT_MS, 0).toDouble())
            putDouble("fullUntil", prefs.getLong(NativeBatteryMonitorService.KEY_FULL_SNOOZE_UNTIL, 0)
                .takeIf { it > System.currentTimeMillis() }?.toDouble() ?: 0.0)
            putDouble("until", prefs.getLong(NativeBatteryMonitorService.KEY_SNOOZE_UNTIL, 0).toDouble())
        })
    }

    @ReactMethod
    fun respondToAlarm(full: Boolean, minutes: Int) {
        NativeAlarmService.respond(reactApplicationContext, full, minutes)
    }

    @ReactMethod
    fun setQuietHours(startMinutes: Int, endMinutes: Int) {
        prefs().edit()
            .putInt(NativeBatteryMonitorService.KEY_QUIET_START, startMinutes)
            .putInt(NativeBatteryMonitorService.KEY_QUIET_END, endMinutes)
            .apply()
        NativeBatteryMonitorService.recheck(reactApplicationContext)
        QuietHoursScheduler.reschedule(reactApplicationContext)
    }

    @ReactMethod
    fun scheduleQuietHours() {
        QuietHoursScheduler.reschedule(reactApplicationContext)
    }

    /** Shows the system time picker; resolves minutes after midnight, or null if cancelled. */
    @ReactMethod
    fun showTimePicker(minutes: Int, promise: Promise) {
        val activity = reactApplicationContext.currentActivity
        if (activity == null) {
            promise.resolve(null)
            return
        }
        activity.runOnUiThread {
            if (activity.isFinishing || activity.isDestroyed) {
                promise.resolve(null)
                return@runOnUiThread
            }
            var settled = false
            fun settle(value: Int?) {
                if (settled) return
                settled = true
                promise.resolve(value)
            }
            val dialog = TimePickerDialog(
                activity,
                { _, hour, minute ->
                    settle(hour * 60 + minute)
                },
                minutes / 60, minutes % 60, DateFormat.is24HourFormat(activity)
            )
            dialog.setOnDismissListener { settle(null) }
            dialog.show()
        }
    }

    @ReactMethod
    fun startMonitoring() {
        NativeBatteryMonitorService.start(reactApplicationContext)
    }

    @ReactMethod
    fun stopMonitoring() {
        NativeBatteryMonitorService.stop(reactApplicationContext)
        NativeAlarmService.stop(reactApplicationContext)
    }

    @ReactMethod
    fun setSnoozeUntil(timestampMs: Double) {
        prefs().edit().putLong(NativeBatteryMonitorService.KEY_SNOOZE_UNTIL, timestampMs.toLong()).apply()
    }

    @ReactMethod
    fun startAlarm() {
        NativeAlarmService.start(reactApplicationContext)
    }

    @ReactMethod
    fun stopAlarm() {
        NativeAlarmService.stop(reactApplicationContext)
    }

    @ReactMethod
    fun previewAlarm() {
        AlarmPreviewPlayer.play(reactApplicationContext, fullCharge = false)
    }

    @ReactMethod
    fun previewFullChargeAlarm() {
        AlarmPreviewPlayer.play(reactApplicationContext, fullCharge = true)
    }

    @ReactMethod
    fun stopPreviewAlarm() {
        AlarmPreviewPlayer.stop()
    }

    @ReactMethod
    fun recheckBattery() {
        NativeBatteryMonitorService.recheck(reactApplicationContext)
    }

    @ReactMethod
    fun isAlarmActive(promise: Promise) {
        promise.resolve(AlarmPreviewPlayer.alarmActive)
    }

    @ReactMethod
    fun getLowBatteryAlerting(promise: Promise) {
        promise.resolve(
            prefs().getBoolean(NativeBatteryMonitorService.KEY_LOW_BATTERY_ALARM_ACTIVE, false)
        )
    }

    @ReactMethod
    fun getSnoozed(promise: Promise) {
        val until = prefs().getLong(NativeBatteryMonitorService.KEY_SNOOZE_UNTIL, 0L)
        promise.resolve(until > System.currentTimeMillis())
    }

    private fun prefs() = reactApplicationContext.getSharedPreferences(
        NativeBatteryMonitorService.PREFS_NAME, Context.MODE_PRIVATE
    )
}
