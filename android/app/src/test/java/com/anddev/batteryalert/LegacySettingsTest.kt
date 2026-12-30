package com.anddev.batteryalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import com.anddev.batteryalert.NativeBatteryMonitorService.Companion as Monitor

class LegacySettingsTest {
    @Test fun aNewInstallImportsNothing() = assertEquals(emptyMap<String, Any>(), legacyValues(emptyMap()))

    @Test fun anUpgradeKeepsItsSettingsAndSkipsSetup() {
        val values = legacyValues(
            mapOf(
                "@battery_threshold" to "33", "@monitoring_enabled" to "false", "@quiet_start_minutes" to "1350",
                "@full_charge_alert_enabled" to "true", "@onboarding" to "done",
            ),
        )
        assertEquals(33, values[Monitor.KEY_THRESHOLD])
        assertEquals(1350, values[Monitor.KEY_QUIET_START])
        assertEquals(false, values[Monitor.KEY_MONITORING_ENABLED])
        assertEquals(true, values[Monitor.KEY_FULL_CHARGE_ALERT_ENABLED])
    }

    @Test fun setupInProgressContinues() {
        val values = legacyValues(mapOf("@onboarding" to "started", "@battery_threshold" to "24"))
        assertEquals(24, values[Monitor.KEY_THRESHOLD])
        assertFalse(Monitor.KEY_MONITORING_ENABLED in values)
    }

    @Test fun theOldNotifyOnlyModeCountsAsOff() {
        val values = legacyValues(mapOf("@full_charge_alert_enabled" to "true", "@full_charge_use_alarm" to "false"))
        assertEquals(false, values[Monitor.KEY_FULL_CHARGE_ALERT_ENABLED])
    }
}
