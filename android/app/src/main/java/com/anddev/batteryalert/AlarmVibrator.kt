package com.anddev.batteryalert

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

object AlarmVibrator {
    private val alarmAudioAttributes: AudioAttributes by lazy {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }

    private fun vibrator(context: Context): Vibrator {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    fun startRepeating(context: Context) = vibrate(context, longArrayOf(0, 800, 400), 0)

    fun pulse(context: Context) = vibrate(context, longArrayOf(0, 500), -1)

    @Suppress("DEPRECATION")
    private fun vibrate(context: Context, pattern: LongArray, repeat: Int) {
        val v = vibrator(context)
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            v.vibrate(pattern, repeat, alarmAudioAttributes)
            return
        }
        val effect = VibrationEffect.createWaveform(pattern, repeat)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            v.vibrate(effect, alarmAudioAttributes)
        }
    }

    fun stop(context: Context) {
        vibrator(context).cancel()
    }
}
