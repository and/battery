package com.anddev.batteryalert

import org.junit.Assert.*
import org.junit.Test

class DrainEstimatorTest {
    private val drain = DrainEstimator()
    private var now = 0L
    private var level = 34

    private fun drop(minutes: Int, on: Boolean = true): DrainEstimate? {
        drain.screenChanged(on, now)
        now += minutes * 60_000L
        return drain.record(--level, on, now)
    }

    @Test fun waitsForHistoryAndResetsOnRecovery() {
        drain.record(level, true, now)
        assertNull(drop(10))
        assertNull(drop(10))
        val prediction = drop(10)!!
        assertEquals(310.0, prediction.minutes, 0.01)
        assertEquals("About 4 hr to 6 hr left", prediction.range)
        assertEquals(prediction, drain.record(level, true, now + 500))
        assertNull(drain.record(35, true, now + 1000))
    }

    @Test fun comparesOnlySimilarUsage() {
        drain.record(level, false, now)
        repeat(5) { drop(30, false) }
        repeat(2) { drop(6) }
        assertNull(drop(6)!!.spike)
        repeat(2) { drop(6) }
        repeat(2) { drop(2) }
        val fast = drop(2)!!
        assertEquals(3, fast.spike)
        assertEquals(42.0, fast.minutes, 0.01)
    }

    @Test fun weightsMixedUsageByTime() {
        drain.record(level, false, now)
        repeat(3) { drop(12, false) }
        repeat(3) { drop(4) }
        repeat(3) {
            drain.screenChanged(false, now)
            drain.screenChanged(true, now + 300_000)
            val mixed = drop(10)!!
            if (it == 2) assertEquals(level * 6.0, mixed.minutes, 0.01)
        }
    }
}

class LowAlarmTest {
    @Test fun respectsThresholdTimeAndAlarmControls() {
        fun sounds(
            level: Int = 30,
            minutes: Double = 120.0,
            enabled: Boolean = true,
            powered: Boolean = false,
            quiet: Boolean = false,
            snoozed: Boolean = false,
        ) = shouldSoundLowAlarm(
            level, 20, DrainEstimate(30, minutes, null), enabled, powered, snoozed, quiet,
        )

        assertTrue(sounds())
        assertFalse(sounds(minutes = 120.1))
        assertFalse(sounds(enabled = false))
        assertFalse(sounds(level = 29))
        assertFalse(sounds(powered = true))
        assertFalse(sounds(quiet = true))
        assertFalse(sounds(snoozed = true))
        assertTrue(sounds(level = 20, enabled = false))
        assertFalse(shouldSoundLowAlarm(30, 20, null, true, false, false, false))
    }
}
