package com.anddev.batteryalert

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper

/** Short alarm sample for settings preview — no foreground service or notification. */
object AlarmPreviewPlayer {
    private const val PREVIEW_MS = 3000L

    @Volatile
    var alarmActive = false
    private var stopWatching: (() -> Unit)? = null
    private var player: MediaPlayer? = null
    private var appContext: Context? = null
    private var vibratingPreview = false
    private val handler = Handler(Looper.getMainLooper())
    private var stopRunnable: Runnable? = null

    fun play(context: Context, fullCharge: Boolean = false) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { play(context, fullCharge) }
            return
        }
        if (alarmActive) return
        stop()
        val appCtx = context.applicationContext
        appContext = appCtx
        val output = RingerAlertBehavior.getOutput(appCtx)
        if (output == AlertOutput.SOUND) {
            val resId = if (fullCharge) R.raw.alarm_full else R.raw.alarm
            val mp = MediaPlayer()
            try {
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                appCtx.resources.openRawResourceFd(resId).use { afd ->
                    mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
                mp.isLooping = true
                mp.prepare()
                mp.start()
                player = mp
                scheduleAutoStop()
            } catch (e: Exception) {
                android.util.Log.e("AlarmPreviewPlayer", "Preview failed", e)
                mp.release()
            }
        } else if (output == AlertOutput.VIBRATION) {
            vibratingPreview = true
            if (fullCharge) {
                AlarmVibrator.pulse(appCtx)
            } else {
                AlarmVibrator.startRepeating(appCtx)
            }
            scheduleAutoStop()
        }
        if (stopRunnable != null) {
            stopWatching = RingerAlertBehavior.watch(appCtx) {
                if (RingerAlertBehavior.getOutput(appCtx) != output) stop()
            }
        }
    }

    private fun scheduleAutoStop() {
        val runnable = Runnable { stop() }
        stopRunnable = runnable
        handler.postDelayed(runnable, PREVIEW_MS)
    }

    fun stop() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { stop() }
            return
        }
        stopWatching?.invoke()
        stopWatching = null
        stopRunnable?.let { handler.removeCallbacks(it) }
        stopRunnable = null
        if (vibratingPreview) {
            vibratingPreview = false
            appContext?.let { AlarmVibrator.stop(it) }
        }
        try {
            player?.stop()
        } catch (_: Exception) {
        } finally {
            player?.release()
            player = null
        }
    }
}
