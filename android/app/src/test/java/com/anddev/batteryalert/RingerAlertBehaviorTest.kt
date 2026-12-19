package com.anddev.batteryalert

import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Test

class RingerAlertBehaviorTest {
    @Test fun normalUsesAlarmStream() {
        assertEquals(AlertOutput.SOUND, RingerAlertBehavior.forMode(AudioManager.RINGER_MODE_NORMAL))
    }

    @Test fun vibrateUsesOnlyHaptics() {
        assertEquals(AlertOutput.VIBRATION, RingerAlertBehavior.forMode(AudioManager.RINGER_MODE_VIBRATE))
    }

    @Test fun silentOrUnknownDoesNotInterrupt() {
        assertEquals(AlertOutput.SILENT, RingerAlertBehavior.forMode(AudioManager.RINGER_MODE_SILENT))
        assertEquals(AlertOutput.SILENT, RingerAlertBehavior.forMode(-1))
    }
}
