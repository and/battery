package com.anddev.batteryalert

import com.anddev.batteryalert.ui.AlarmState
import com.anddev.batteryalert.ui.Battery
import com.anddev.batteryalert.ui.HomeText
import com.anddev.batteryalert.ui.clock
import com.anddev.batteryalert.ui.fromNoon
import com.anddev.batteryalert.ui.homeText
import com.anddev.batteryalert.ui.moveTime
import com.anddev.batteryalert.ui.quietSpans
import com.anddev.batteryalert.ui.redness
import com.anddev.batteryalert.ui.setupSteps
import com.anddev.batteryalert.ui.snapLevel
import com.anddev.batteryalert.ui.timeLeft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiTextTest {
    private val range = "About 4 hr to 6 hr left"
    private fun text(s: AlarmState, b: Battery): HomeText = homeText(s, b) { "at$it" }

    @Test fun onBatteryTheEstimateIsTheHeadline() {
        val live = text(AlarmState(range = range), Battery(50))
        assertEquals(range, live.headline)
        assertEquals("On battery", live.detail)
        assertEquals("Based on previous use", text(AlarmState(range = range, previousEstimate = true), Battery(50)).detail)
        assertEquals("Estimating battery life from recent use…", text(AlarmState(), Battery(50)).headline)
        assertEquals("Turn on monitoring to estimate battery life", text(AlarmState(lowOn = false), Battery(50)).headline)
    }

    @Test fun chargingCountsToTheChosenLevel() {
        val charging = Battery(50, charging = true, chargeMinutes = 50.0)
        val all = text(AlarmState(range = range), charging)
        assertEquals("100% in about 50 min", all.headline)
        assertEquals("", all.detail)
        assertEquals("About 4 hr to 6 hr on battery", all.remaining)
        assertEquals(all.headline, all.batteryLine)
        assertEquals("80% in about 30 min", text(AlarmState(fullOn = true, target = 80), charging).headline)
        assertEquals("Charging", text(AlarmState(range = range), charging.copy(chargeMinutes = null)).detail)
        assertEquals("Ready to unplug", text(AlarmState(fullOn = true, target = 80), charging.copy(level = 85)).headline)
        assertEquals("Fully charged", text(AlarmState(), Battery(100, charging = true, full = true)).headline)
    }

    @Test fun alarmsComeBeforeEverythingElse() {
        val quiet = AlarmState(quietNow = true, quietEnd = 420)
        assertEquals("Quiet until 07:00", text(quiet, Battery(50)).headline)
        assertEquals("Snoozed", text(quiet.copy(lowSnoozedUntil = 5), Battery(15)).headline)
        assertEquals("Rings again at at5 unless you plug in.", text(quiet.copy(lowSnoozedUntil = 5), Battery(15)).detail)
        val charging = Battery(100, charging = true)
        assertEquals("Rings again at at7 unless you unplug.", text(AlarmState(fullSnoozedUntil = 7), charging).detail)
        assertEquals("Plug in\nnow", text(AlarmState(lowRinging = true), Battery(15)).headline)
        val full = text(AlarmState(fullRinging = true, target = 80, fullReachedAt = 9), charging)
        assertEquals("Unplug it", full.headline)
        assertEquals("Reached 80% at at9.", full.detail)
    }

    @Test fun numberReddensFrom15PointsAboveTheThresholdDownTo5() {
        assertEquals(listOf(0f, 0f, 0.5f, 1f, 1f), listOf(100, 35, 20, 5, 1).map { redness(it, 20) })
    }

    @Test fun timesRead() {
        assertEquals(
            listOf("2 hr 5 min", "2 hr", "15 min", "1 min", "1 min", "1 min"),
            listOf(7_500_000L, 7_200_000, 872_000, 60_000, 7_200, 0).map(::timeLeft),
        )
        assertEquals("07:05", clock(425))
    }

    @Test fun handlesSnapAndStayInRange() {
        assertEquals(listOf(5, 23, 50), listOf(1f, 23.4f, 70f).map { snapLevel(it, false) })
        assertEquals(listOf(60, 85, 100), listOf(20f, 83f, 104f).map { snapLevel(it, true) })
    }

    @Test fun sleepHandlesSnapToQuartersAndKeepApart() {
        assertTrue(fromNoon(22 * 60) < fromNoon(7 * 60))
        assertEquals(22 * 60 + 15, moveTime(608, 420))
        assertNull(moveTime(0, 690))
        assertEquals(720, moveTime(0, 810))
        // Handles 30 minutes apart may move away from each other, never closer.
        val start = 22 * 60
        val end = start + 30
        assertEquals(22 * 60 + 45, moveTime(fromNoon(end) + 15, start, end))
        assertNull(moveTime(fromNoon(end) - 15, start, end))
    }

    @Test fun quietHoursAcrossNoonAreTwoPieces() {
        assertEquals(emptyList<IntRange>(), quietSpans(1320, 1320))
        assertEquals(listOf(600..1140), quietSpans(1320, 420))
        assertEquals(listOf(0..240, 1200..1440), quietSpans(480, 960))
    }

    @Test fun setupSkipsWhatIsAlreadyAllowed() {
        assertEquals(listOf(0, 1, 2, 3, 4), setupSteps(notifications = false, exempt = false))
        assertEquals(listOf(0, 1, 2, 4), setupSteps(notifications = true, exempt = false))
        assertEquals(listOf(0, 1, 2), setupSteps(notifications = true, exempt = true))
    }
}
