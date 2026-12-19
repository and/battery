package com.anddev.batteryalert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat

enum class AlertOutput { SOUND, VIBRATION, SILENT }

object RingerAlertBehavior {
    fun getOutput(context: Context): AlertOutput =
        forMode(context.getSystemService(AudioManager::class.java).ringerMode)

    // USAGE_ALARM already applies the system alarm volume, including live changes to/from zero.
    fun forMode(mode: Int): AlertOutput = when (mode) {
        AudioManager.RINGER_MODE_NORMAL -> AlertOutput.SOUND
        AudioManager.RINGER_MODE_VIBRATE -> AlertOutput.VIBRATION
        else -> AlertOutput.SILENT
    }

    fun watch(context: Context, onChange: () -> Unit): () -> Unit {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = onChange()
        }
        ContextCompat.registerReceiver(
            context, receiver, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        return { context.unregisterReceiver(receiver) }
    }
}
