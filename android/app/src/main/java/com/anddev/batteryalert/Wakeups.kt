package com.anddev.batteryalert

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper

/** One-shot wake-ups that re-run the alarm policy when a snooze ends. */
internal object Wakeups {
    const val SNOOZE = 7103
    const val PAUSE = 7104
    const val FULL_SNOOZE = 7105

    fun at(context: Context, code: Int, until: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = pending(context, code)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, pi)
            // Keep the foreground process precise when Android batches wakeups.
            val app = context.applicationContext
            Handler(Looper.getMainLooper()).postDelayed(
                { NativeBatteryMonitorService.recheck(app) },
                (until - System.currentTimeMillis()).coerceAtLeast(0) + 50,
            )
        }
    }

    fun cancel(context: Context, code: Int) {
        context.getSystemService(AlarmManager::class.java).cancel(pending(context, code))
    }

    /** Alarms do not survive a reboot. Set the pending ones again. */
    fun restore(context: Context) {
        val prefs = context.getSharedPreferences(NativeBatteryMonitorService.PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        mapOf(
            SNOOZE to NativeBatteryMonitorService.KEY_SNOOZE_UNTIL,
            PAUSE to NativeBatteryMonitorService.KEY_PAUSE_UNTIL,
            FULL_SNOOZE to NativeBatteryMonitorService.KEY_FULL_SNOOZE_UNTIL,
        ).forEach { (code, key) ->
            val until = prefs.getLong(key, 0L)
            if (until > now) at(context, code, until)
        }
    }

    private fun pending(context: Context, code: Int) = PendingIntent.getBroadcast(
        context, code, Intent(context, QuietHoursAlarmReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
