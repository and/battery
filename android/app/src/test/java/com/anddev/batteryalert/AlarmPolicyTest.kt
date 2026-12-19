package com.anddev.batteryalert

import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmPolicyTest {
    @Test fun targetIsBoundedAndSnapped() {
        assertEquals(listOf(60, 60, 65, 80, 100, 100), listOf(0, 62, 63, 79, 98, 115).map(::chargeTarget))
    }

    @Test fun chargeIsIndependentOfLowBatteryAndFiresOnlyOnce() {
        fun decide(level: Int = 80, enabled: Boolean = true, plugged: Boolean = true,
                   notified: Boolean = false, active: Boolean = false, quiet: Boolean = false) =
            chargeAction(enabled, plugged, level, 80, notified, active, quiet)
        assertEquals(ChargeAction.WAIT, decide(79))
        assertEquals(ChargeAction.RING, decide())
        assertEquals(ChargeAction.RING, decide(85, notified = true, active = true))
        assertEquals(ChargeAction.WAIT, decide(85, notified = true))
        assertEquals(ChargeAction.RESET, decide(plugged = false))
        assertEquals(ChargeAction.RESET, decide(enabled = false))
        assertEquals(ChargeAction.QUIET, decide(quiet = true))
        assertEquals(ChargeAction.QUIET, decide(notified = true, active = true, quiet = true))
    }
}
