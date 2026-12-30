package com.anddev.batteryalert.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.BatteryManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.anddev.batteryalert.AlarmPreviewPlayer
import com.anddev.batteryalert.DrainEstimate
import com.anddev.batteryalert.FullChargeNotifier
import com.anddev.batteryalert.QuietHours
import com.anddev.batteryalert.prefs
import kotlinx.coroutines.delay
import com.anddev.batteryalert.NativeBatteryMonitorService.Companion as Monitor

internal data class Battery(
    val level: Int = 100,
    val charging: Boolean = false,
    val full: Boolean = false,
    /** Android's own estimate of the time to 100%. */
    val chargeMinutes: Double? = null,
)

/** Everything the home screen shows, read in one go. Times are 0 when they do not apply. */
internal data class AlarmState(
    val lowOn: Boolean = true,
    val fullOn: Boolean = false,
    val threshold: Int = Monitor.DEFAULT_THRESHOLD,
    val target: Int = 100,
    val quietOn: Boolean = true,
    val quietNow: Boolean = false,
    val quietStart: Int = Monitor.DEFAULT_QUIET_START,
    val quietEnd: Int = Monitor.DEFAULT_QUIET_END,
    val autoResume: Boolean = true,
    val lowRinging: Boolean = false,
    val fullRinging: Boolean = false,
    /** An alarm sound or vibration is playing, so previews have to wait. */
    val alarmActive: Boolean = false,
    val lowSnoozedUntil: Long = 0,
    val fullSnoozedUntil: Long = 0,
    val fullReachedAt: Long = 0,
    val pausedUntil: Long = 0,
    val pauseMinutes: Int = 0,
    val range: String? = null,
    val until: String? = null,
    val notice: String? = null,
    val previousEstimate: Boolean = false,
) {
    val ringing get() = lowRinging || fullRinging
}

internal fun readBattery(context: Context, intent: Intent?): Battery {
    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    if (intent == null || level < 0 || scale <= 0) return Battery()
    val charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    val full = charging &&
        intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_FULL
    val left = if (charging && !full && Build.VERSION.SDK_INT >= 28)
        context.getSystemService(BatteryManager::class.java).computeChargeTimeRemaining() else -1L
    return Battery(level * 100 / scale, charging, full, if (left > 0) left / 60_000.0 else null)
}

internal fun readAlarms(prefs: SharedPreferences, battery: Battery): AlarmState {
    val now = System.currentTimeMillis()
    fun future(key: String) = prefs.getLong(key, 0).takeIf { it > now } ?: 0
    val active = AlarmPreviewPlayer.alarmActive
    val full = active && prefs.getBoolean(Monitor.KEY_FULL_CHARGE_ALARM_ACTIVE, false)
    val snoozed = future(Monitor.KEY_SNOOZE_UNTIL)
    val lowOn = prefs.getBoolean(Monitor.KEY_MONITORING_ENABLED, true)
    val fullOn = prefs.getBoolean(Monitor.KEY_FULL_CHARGE_ALERT_ENABLED, false)

    // The live estimate belongs to one level. Without it, use the rate from last time.
    val live = Monitor.forecast?.takeIf {
        (lowOn || fullOn) && !battery.charging && it.estimate.level == battery.level
    }
    val rate = prefs.getFloat(Monitor.KEY_MINUTES_PER_PERCENT, 0f)
    val estimate = live?.estimate
        ?: if (rate > 0 && battery.level in 1..100) DrainEstimate(battery.level, rate.toDouble() * battery.level, null)
        else null

    return AlarmState(
        lowOn = lowOn,
        fullOn = fullOn,
        threshold = prefs.getInt(Monitor.KEY_THRESHOLD, Monitor.DEFAULT_THRESHOLD),
        target = FullChargeNotifier.target(prefs),
        quietOn = prefs.getBoolean(Monitor.KEY_QUIET_ENABLED, true),
        quietNow = QuietHours.isInQuietHours(prefs),
        quietStart = prefs.getInt(Monitor.KEY_QUIET_START, Monitor.DEFAULT_QUIET_START),
        quietEnd = prefs.getInt(Monitor.KEY_QUIET_END, Monitor.DEFAULT_QUIET_END),
        autoResume = prefs.getBoolean(Monitor.KEY_AUTO_RESUME, true),
        lowRinging = !full && snoozed == 0L && prefs.getBoolean(Monitor.KEY_LOW_BATTERY_ALARM_ACTIVE, false),
        fullRinging = full,
        alarmActive = active,
        lowSnoozedUntil = snoozed,
        fullSnoozedUntil = future(Monitor.KEY_FULL_SNOOZE_UNTIL),
        fullReachedAt = prefs.getLong(Monitor.KEY_FULL_CHARGE_REACHED_AT_MS, 0),
        pausedUntil = Monitor.pausedUntil(prefs),
        pauseMinutes = prefs.getInt(Monitor.KEY_PAUSE_MINUTES, 0),
        range = estimate?.range,
        until = live?.until,
        notice = estimate?.notice,
        previousEstimate = estimate != null && live == null,
    )
}

/** The battery, updated by Android while the screen is in use. */
@Composable
internal fun rememberBattery(): Battery {
    val context = LocalContext.current
    val filter = remember { IntentFilter(Intent.ACTION_BATTERY_CHANGED) }
    var battery by remember { mutableStateOf(readBattery(context, context.registerReceiver(null, filter))) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                battery = readBattery(c, intent)
            }
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return battery
}

/** Alarm state, read again whenever a saved value changes, and each second for the times. */
@Composable
internal fun rememberAlarms(battery: Battery): AlarmState {
    val prefs = LocalContext.current.prefs
    var state by remember { mutableStateOf(readAlarms(prefs, battery)) }
    DisposableEffect(prefs, battery) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> state = readAlarms(prefs, battery) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    WhileVisible(battery) { state = readAlarms(prefs, battery) }
    return state
}

/** Runs [tick] at once and then every second, only while the app is on screen. */
@Composable
internal fun WhileVisible(key: Any?, tick: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, key) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                tick()
                delay(1000)
            }
        }
    }
}
