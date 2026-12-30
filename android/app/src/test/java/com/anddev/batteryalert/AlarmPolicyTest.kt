package com.anddev.batteryalert

import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmPolicyTest {
    @Test fun targetIsBoundedAndSnapped() {
        assertEquals(listOf(60, 60, 65, 80, 100, 100), listOf(0, 62, 63, 79, 98, 115).map(::chargeTarget))
    }

    @Test fun lowBatteryAlarmTurnsBackOnAfterClimbingPastHalf() {
        fun decide(level: Int, armed: Boolean, monitoring: Boolean = false, auto: Boolean = true) =
            resumeAction(monitoring, auto, armed, level)
        // Switched off on a well-charged phone: stays off.
        assertEquals(ResumeAction.NONE, decide(80, armed = false))
        assertEquals(ResumeAction.ARM, decide(50, armed = false))
        assertEquals(ResumeAction.NONE, decide(30, armed = true))
        assertEquals(ResumeAction.NONE, decide(50, armed = true))
        assertEquals(ResumeAction.ENABLE, decide(51, armed = true))
        assertEquals(ResumeAction.NONE, decide(51, armed = false, auto = false))
        assertEquals(ResumeAction.DISARM, decide(51, armed = true, auto = false))
        assertEquals(ResumeAction.DISARM, decide(30, armed = true, monitoring = true))
    }

    @Test fun snoozeLengthsReadShort() {
        assertEquals(listOf("5 min", "1 hour"), listOf(5, 60).map(::snoozeLabel))
    }

    @Test fun messagesJoinWithCommas() {
        assertEquals(
            "About 5 hr left, until around 9 PM",
            phrases(null, "About 5 hr left", "Until around 9 PM", null),
        )
        assertEquals("", phrases(null))
    }

    @Test fun durationsReadNaturally() {
        assertEquals(listOf("30 minutes", "1 hour", "8 hours"), listOf(30, 60, 480).map(::durationLabel))
    }

    @Test fun chargeIsIndependentOfLowBatteryAndFiresOnlyOnce() {
        fun decide(level: Int = 80, enabled: Boolean = true, plugged: Boolean = true,
                   notified: Boolean = false, active: Boolean = false, quiet: Boolean = false,
                   snoozeEnded: Boolean = false) =
            chargeAction(enabled, plugged, level, 80, notified, active, quiet, snoozeEnded)
        assertEquals(ChargeAction.WAIT, decide(79))
        assertEquals(ChargeAction.RING, decide())
        assertEquals(ChargeAction.RING, decide(85, notified = true, active = true))
        assertEquals(ChargeAction.WAIT, decide(85, notified = true))
        assertEquals(ChargeAction.RESET, decide(plugged = false))
        assertEquals(ChargeAction.RESET, decide(enabled = false))
        assertEquals(ChargeAction.QUIET, decide(quiet = true))
        assertEquals(ChargeAction.QUIET, decide(notified = true, active = true, quiet = true))
        // A snoozed charge alarm rings again when the snooze ends, unless it is unplugged.
        assertEquals(ChargeAction.RING, decide(85, notified = true, snoozeEnded = true))
        assertEquals(ChargeAction.RESET, decide(plugged = false, notified = true, snoozeEnded = true))
    }
}
