package com.anddev.batteryalert

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.anddev.batteryalert.NativeBatteryMonitorService.Companion as Monitor

/**
 * Versions before 2.0 kept a second copy of the settings in React Native's storage.
 * Copies across whatever the app's own preferences do not have yet, once.
 */
internal object LegacySettings {
    private const val IMPORTED = "legacy_imported"
    const val NOTHING_ASKED = "nothing_bg_asked"

    fun import(context: Context) {
        val prefs = context.prefs
        if (prefs.getBoolean(IMPORTED, false)) return
        val missing = legacyValues(read(context)).filterKeys { !prefs.contains(it) }
        prefs.edit().apply {
            missing.forEach { (key, value) ->
                when (value) {
                    is Int -> putInt(key, value)
                    is Boolean -> putBoolean(key, value)
                }
            }
            putBoolean(IMPORTED, true)
        }.commit()
    }

    private fun read(context: Context): Map<String, String> {
        val file = context.getDatabasePath("RKStorage")
        if (!file.exists()) return emptyMap()
        return try {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                db.rawQuery("SELECT key, value FROM catalystLocalStorage", null).use { rows ->
                    buildMap {
                        while (rows.moveToNext()) if (!rows.isNull(1)) put(rows.getString(0), rows.getString(1))
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("LegacySettings", "Unable to read old settings", e)
            emptyMap()
        }
    }
}

/** Old stored text as values for the app's preferences. */
internal fun legacyValues(old: Map<String, String>): Map<String, Any> = buildMap {
    fun number(from: String, to: String) = old[from]?.toIntOrNull()?.let { put(to, it) }
    number("@battery_threshold", Monitor.KEY_THRESHOLD)
    number("@quiet_start_minutes", Monitor.KEY_QUIET_START)
    number("@quiet_end_minutes", Monitor.KEY_QUIET_END)
    number("@onboarding_charge_level", FullChargeNotifier.TARGET)
    old["@full_charge_alert_enabled"]?.let {
        // An alert without the alarm was the old notify-only mode. It counts as off.
        val on = it == "true" && old["@full_charge_use_alarm"] != "false"
        put(Monitor.KEY_FULL_CHARGE_ALERT_ENABLED, on)
        put(Monitor.KEY_FULL_CHARGE_USE_ALARM, on)
    }
    if (old["@nothing_bg_asked"] == "true") put(LegacySettings.NOTHING_ASKED, true)
    // Having the monitoring value means setup is finished, so leave it out for a setup in progress.
    if (old.isNotEmpty() && old["@onboarding"] != "started") {
        put(Monitor.KEY_MONITORING_ENABLED, old["@monitoring_enabled"] != "false")
    }
}
