package com.anddev.batteryalert

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.text.format.DateFormat
import java.util.Date
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class NativeBatteryMonitorService : Service() {

    private var batteryReceiver: BroadcastReceiver? = null

    private var drain = DrainEstimator()

    private var status: String? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        startForeground(NOTIF_ID, buildNotification())
        if (batteryReceiver == null) {
            registerBatteryReceiver()
        }
        QuietHoursScheduler.reschedule(this)
        return START_STICKY
    }

    private fun registerBatteryReceiver() {
        batteryReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_BATTERY_CHANGED -> handleBatteryChanged(intent)
                    Intent.ACTION_POWER_CONNECTED -> {
                        resetDrain()
                        NativeAlarmService.stop(this@NativeBatteryMonitorService)
                    }
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF ->
                        drain.screenChanged(intent.action == Intent.ACTION_SCREEN_ON, SystemClock.elapsedRealtime())
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        // Only Android can send these broadcasts, so "exported" is safe. Before Android 13,
        // "not exported" makes Android withhold the first battery reading, and a phone
        // restarted on a low battery stays silent until the battery changes.
        ContextCompat.registerReceiver(this, batteryReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    private fun handleBatteryChanged(intent: Intent) {
        evaluate(this, intent) { pct, powered ->
            if (powered) {
                resetDrain()
            } else if (pct != drain.level) {
                val interactive = getSystemService(PowerManager::class.java).isInteractive
                publish(drain.record(pct, interactive, SystemClock.elapsedRealtime()))
            }
        }
    }

    private fun resetDrain() {
        if (drain.level != -1) {
            drain = DrainEstimator()
            publish(null)
        }
    }

    private fun publish(next: DrainEstimate?) {
        if (forecast == null && next == null) return
        forecast = next?.let {
            // Keep only a display fallback. Alarm decisions use the live forecast.
            getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putFloat(KEY_MINUTES_PER_PERCENT, (it.minutes / it.level).toFloat())
                .apply()
            val roundedMinutes = kotlin.math.round(it.minutes / 15).toLong() * 15
            val end = Date(System.currentTimeMillis() + roundedMinutes * 60_000)
            val day = when {
                android.text.format.DateUtils.isToday(end.time) -> ""
                else -> java.text.SimpleDateFormat("MMM d", java.util.Locale.getDefault()).format(end) + " "
            }
            val until = if (it.minutes < 15) null
                else "Until around $day${DateFormat.getTimeFormat(this).format(end)}"
            Forecast(it, until)
        }
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
    }

    private fun buildNotification() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_battery_monitor)
        .setContentTitle("Battery Alert")
        .setContentText(statusText().also { status = it })
        .setStyle(NotificationCompat.BigTextStyle().bigText(status))
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setOngoing(true)
        .setShowWhen(false)
        .setContentIntent(openAppPendingIntent(this))
        // Android 14+ lets users swipe away foreground-service notifications. Restart
        // the service on swipe so it re-posts the notification and the status bar icon.
        .setDeleteIntent(
            PendingIntent.getService(
                this, 0, Intent(this, NativeBatteryMonitorService::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        .build()

    private fun statusText(): String {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val until = pausedUntil(prefs)
        val note = if (until == 0L) null
            else "All alarms snoozed until ${DateFormat.getTimeFormat(this).format(Date(until))}"
            ?: if (awaitingResume(prefs)) "Low battery alarm is off. It turns back on above $RESUME_LEVEL%." else null
        return phrases(note, forecast?.summary)
            .ifEmpty { "Monitoring battery..." }
    }

    private fun ensureChannel() {
        if (android.os.Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Battery Monitoring", NotificationManager.IMPORTANCE_HIGH).apply {
                    setShowBadge(false)
                    enableVibration(false)
                    setSound(null, null)
                }
            )
        }
    }

    override fun onDestroy() {
        batteryReceiver?.let { unregisterReceiver(it) }
        batteryReceiver = null
        instance = null
        forecast = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    data class Forecast(val estimate: DrainEstimate, val until: String?) {
        val summary = phrases(estimate.range, until, estimate.notice)
    }

    companion object {
        @Volatile
        var forecast: Forecast? = null
            private set
        const val KEY_MINUTES_PER_PERCENT = "last_minutes_per_percent"
        const val KEY_EARLY_WARNING = "early_warning"
        const val KEY_PAUSE_UNTIL = "pause_until"
        const val KEY_PAUSE_MINUTES = "pause_minutes"
        const val KEY_QUIET_ENABLED = "quiet_enabled"
        const val KEY_LOCK_SCREEN = "lock_screen_alarm"
        const val KEY_FULL_SNOOZE_UNTIL = "full_charge_snooze_until"
        const val KEY_AUTO_RESUME = "auto_resume"
        const val KEY_RESUME_ARMED = "auto_resume_armed"
        const val RESUME_LEVEL = 50
        const val PREFS_NAME = "BatteryAlertPrefs"
        const val KEY_THRESHOLD = "threshold"
        const val KEY_MONITORING_ENABLED = "monitoring_enabled"
        const val KEY_SNOOZE_UNTIL = "snooze_until"
        const val KEY_LOW_BATTERY_ALARM_ACTIVE = "low_battery_alarm_active"
        const val KEY_FULL_CHARGE_ALERT_ENABLED = "full_charge_alert_enabled"
        const val KEY_FULL_CHARGE_USE_ALARM = "full_charge_use_alarm"
        const val KEY_FULL_CHARGE_NOTIFIED = "full_charge_notified"
        const val KEY_FULL_CHARGE_REACHED_AT_MS = "full_charge_reached_at_ms"
        const val KEY_FULL_CHARGE_ALARM_ACTIVE = "full_charge_alarm_active"
        const val KEY_QUIET_START = "quiet_start_minutes"
        const val KEY_QUIET_END = "quiet_end_minutes"
        const val DEFAULT_QUIET_START = 22 * 60
        const val DEFAULT_QUIET_END = 7 * 60
        const val DEFAULT_THRESHOLD = 20
        private const val CHANNEL_ID = "battery_native_monitor_v2"
        const val NOTIF_ID = 9001

        @Volatile
        var currentPercent: Int? = null
            private set

        @Volatile
        private var instance: NativeBatteryMonitorService? = null

        /** When the app-wide snooze ends, or 0 when alarms are free to ring. */
        fun pausedUntil(prefs: android.content.SharedPreferences): Long =
            prefs.getLong(KEY_PAUSE_UNTIL, 0L).takeIf { it > System.currentTimeMillis() } ?: 0L

        /** Updates the ongoing notification when its text is out of date. */
        private fun refreshNotification() {
            val service = instance ?: return
            if (service.statusText() == service.status) return
            service.getSystemService(NotificationManager::class.java)
                .notify(NOTIF_ID, service.buildNotification())
        }

        /** The low battery alarm is off and will turn itself back on. */
        fun awaitingResume(prefs: android.content.SharedPreferences) =
            !prefs.getBoolean(KEY_MONITORING_ENABLED, true) && prefs.getBoolean(KEY_AUTO_RESUME, true)

        /** Whether the battery has to be watched at all. */
        fun enabled(prefs: android.content.SharedPreferences) =
            prefs.getBoolean(KEY_MONITORING_ENABLED, true) ||
                prefs.getBoolean(KEY_FULL_CHARGE_ALERT_ENABLED, false) ||
                prefs.getBoolean(KEY_AUTO_RESUME, true)

        fun readBatteryPercent(context: Context): Int? {
            currentPercent?.let { if (it in 0..100) return it }
            val cap = context.getSystemService(BatteryManager::class.java)
                ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            if (cap != null && cap in 0..100) return cap
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?: return null
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level < 0 || scale <= 0) return null
            val pct = (level * 100) / scale
            return pct.takeIf { it in 0..100 }
        }

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, NativeBatteryMonitorService::class.java),
                )
            } catch (e: Exception) {
                android.util.Log.w("NativeBatteryMonitor", "Unable to start monitor service", e)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, NativeBatteryMonitorService::class.java))
        }

        fun recheck(context: Context) {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?: return
            evaluate(context, intent)
        }

        private fun evaluate(
            context: Context,
            intent: Intent,
            sample: ((Int, Boolean) -> Unit)? = null,
        ) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            if (level < 0) return
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val pct = if (scale > 0) (level * 100) / scale else return
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                           status == BatteryManager.BATTERY_STATUS_FULL
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            if (pct !in 0..100) return
            currentPercent = pct
            sample?.invoke(pct, plugged || charging)
            applyAlarmState(context, prefs, pct, charging, plugged)
        }

        fun applyAlarmState(
            context: Context,
            prefs: android.content.SharedPreferences,
            pct: Int,
            charging: Boolean,
            plugged: Boolean,
        ) {
            if (plugged && prefs.contains(KEY_SNOOZE_UNTIL)) {
                prefs.edit().remove(KEY_SNOOZE_UNTIL).apply()
            }
            when (resumeAction(
                prefs.getBoolean(KEY_MONITORING_ENABLED, true),
                prefs.getBoolean(KEY_AUTO_RESUME, true),
                prefs.getBoolean(KEY_RESUME_ARMED, false),
                pct, RESUME_LEVEL,
            )) {
                ResumeAction.ARM -> prefs.edit().putBoolean(KEY_RESUME_ARMED, true).apply()
                ResumeAction.DISARM -> prefs.edit().remove(KEY_RESUME_ARMED).apply()
                ResumeAction.ENABLE -> prefs.edit()
                    .putBoolean(KEY_MONITORING_ENABLED, true).remove(KEY_RESUME_ARMED).apply()
                ResumeAction.NONE -> Unit
            }
            refreshNotification()
            if (pausedUntil(prefs) != 0L) {
                // The app-wide snooze holds every alarm. They are checked again when it ends.
                NativeAlarmService.stop(context)
                return
            }
            if (FullChargeNotifier.update(context, prefs, pct, plugged)) return
            if (!prefs.getBoolean(KEY_MONITORING_ENABLED, true)) {
                NativeAlarmService.stop(context)
                return
            }
            val threshold = prefs.getInt(KEY_THRESHOLD, DEFAULT_THRESHOLD)
            val snoozeUntil = prefs.getLong(KEY_SNOOZE_UNTIL, 0L)
            val snoozed = snoozeUntil > System.currentTimeMillis()
            val inQuiet = QuietHours.isInQuietHours(prefs)
            if (shouldSoundLowAlarm(
                    pct, threshold, forecast?.estimate,
                    earlyWarning = prefs.getBoolean(KEY_EARLY_WARNING, false),
                    powered = plugged || charging,
                    snoozed = snoozed,
                    quiet = inQuiet,
                )
            ) {
                NativeAlarmService.start(context)
            } else {
                NativeAlarmService.stop(context)
            }
        }
    }
}
