package com.anddev.batteryalert

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import java.util.Date
import com.anddev.batteryalert.NativeBatteryMonitorService.Companion as Monitor

object FullChargeNotifier {
    private const val QUIET_CHANNEL_ID = "battery-full-charge-quiet"
    private const val NOTIF_ID = 9003
    const val TARGET = "charge_target"

    fun target(prefs: SharedPreferences) = chargeTarget(prefs.getInt(TARGET, 100))

    /** A dismissed or silent alert stays acknowledged until unplugged or retargeted. */
    fun update(context: Context, prefs: SharedPreferences, pct: Int, plugged: Boolean): Boolean {
        val active = prefs.getBoolean(Monitor.KEY_FULL_CHARGE_ALARM_ACTIVE, false)
        val notified = prefs.getBoolean(Monitor.KEY_FULL_CHARGE_NOTIFIED, false)
        val snoozeEnded = prefs.getLong(Monitor.KEY_FULL_SNOOZE_UNTIL, 0L) in 1..System.currentTimeMillis()
        val action = chargeAction(
            prefs.getBoolean(Monitor.KEY_FULL_CHARGE_ALERT_ENABLED, false), plugged,
            pct, target(prefs), notified, active, QuietHours.isInQuietHours(prefs), snoozeEnded,
        )
        when (action) {
            ChargeAction.RESET -> cancel(context)
            ChargeAction.WAIT -> if (active) cancel(context)
            ChargeAction.RING, ChargeAction.QUIET -> {
                val ring = action == ChargeAction.RING
                if (!notified || active != ring || snoozeEnded) {
                    val edit = prefs.edit().remove(Monitor.KEY_FULL_SNOOZE_UNTIL)
                        .putBoolean(Monitor.KEY_FULL_CHARGE_NOTIFIED, true)
                        .putBoolean(Monitor.KEY_FULL_CHARGE_ALARM_ACTIVE, ring)
                    if (!notified) edit.putLong(Monitor.KEY_FULL_CHARGE_REACHED_AT_MS, System.currentTimeMillis())
                    edit.apply()
                }
                if (ring) {
                    NativeAlarmService.start(context, NativeAlarmService.KIND_FULL)
                    return true
                }
                showQuietNotification(context, prefs, pct)
            }
        }
        return false
    }

    fun cancel(context: Context) {
        val prefs = context.getSharedPreferences(Monitor.PREFS_NAME, Context.MODE_PRIVATE)
        val active = prefs.getBoolean(Monitor.KEY_FULL_CHARGE_ALARM_ACTIVE, false)
        if (!active && !prefs.getBoolean(Monitor.KEY_FULL_CHARGE_NOTIFIED, false)) return
        if (active) NativeAlarmService.stop(context)
        context.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID)
        prefs.edit().remove(Monitor.KEY_FULL_CHARGE_NOTIFIED)
            .remove(Monitor.KEY_FULL_CHARGE_ALARM_ACTIVE)
            .remove(Monitor.KEY_FULL_SNOOZE_UNTIL)
            .remove(Monitor.KEY_FULL_CHARGE_REACHED_AT_MS).apply()
    }

    fun fullChargeNotificationBody(context: Context, prefs: SharedPreferences): String {
        val reachedAt = prefs.getLong(Monitor.KEY_FULL_CHARGE_REACHED_AT_MS, System.currentTimeMillis())
        val time = DateFormat.getTimeFormat(context).format(Date(reachedAt))
        return "Reached ${target(prefs)}% at $time."
    }

    private fun showQuietNotification(context: Context, prefs: SharedPreferences, pct: Int) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(QUIET_CHANNEL_ID, "Charge target", NotificationManager.IMPORTANCE_LOW)
            )
        }
        nm.notify(NOTIF_ID, NotificationCompat.Builder(context, QUIET_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_battery_monitor)
            .setContentTitle("$pct%, ready to unplug")
            .setContentText(fullChargeNotificationBody(context, prefs))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent(context))
            .build())
    }
}
