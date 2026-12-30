package com.anddev.batteryalert

import android.app.KeyguardManager
import android.graphics.Color
import android.os.Build
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat

class NativeAlarmService : Service() {

    private var player: MediaPlayer? = null
    private var activeKind: String = KIND_LOW
    private val handler = Handler(Looper.getMainLooper())
    private var fullChargeNextRunnable: Runnable? = null
    private var fullChargeEscalationStep = 0
    private var chimeWakeLock: PowerManager.WakeLock? = null
    private var stopWatching: (() -> Unit)? = null
    private var output: AlertOutput? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISMISS) {
            respond(this, intent.getStringExtra(EXTRA_KIND) == KIND_FULL, intent.getIntExtra(EXTRA_MINUTES, 0))
            return START_NOT_STICKY
        }
        val kind = intent?.getStringExtra(EXTRA_KIND)
            ?: if (prefs().getBoolean(NativeBatteryMonitorService.KEY_FULL_CHARGE_ALARM_ACTIVE, false)) KIND_FULL else KIND_LOW
        if (activeKind != kind) {
            stopAllAlertFeedback()
            activeKind = kind
            output = null
        }
        AlarmPreviewPlayer.alarmActive = true
        AlarmPreviewPlayer.stop()
        ensureChannel()
        startForeground(NOTIF_ID, buildNotification(kind))
        if (stopWatching == null) {
            stopWatching = RingerAlertBehavior.watch(this, ::applyOutputForCurrentKind)
        }
        applyOutputForCurrentKind()
        return START_STICKY
    }

    /** Reconcile sound/vibration with ringer mode without restarting the foreground service. */
    private fun applyOutputForCurrentKind() {
        val next = RingerAlertBehavior.getOutput(this)
        // Battery broadcasts and the initial sticky ringer broadcast can repeat.
        if (next == output) return
        stopAllAlertFeedback()
        output = next
        setLowBatteryAlarmActive(activeKind == KIND_LOW)
        if (activeKind == KIND_FULL) {
            fullChargeEscalationStep = 0
            playFullChargeChimeOnce()
        } else when (next) {
            AlertOutput.SOUND -> playSound(loop = true)
            AlertOutput.VIBRATION -> AlarmVibrator.startRepeating(this)
            AlertOutput.SILENT -> Unit
        }
    }

    private fun playFullChargeChimeOnce() {
        when (output) {
            AlertOutput.SOUND -> playSound(loop = false)
            AlertOutput.VIBRATION -> {
                AlarmVibrator.pulse(this)
                scheduleNextFullChargeChime()
            }
            else -> Unit
        }
    }

    private fun scheduleNextFullChargeChime() {
        if (activeKind != KIND_FULL) return
        val gapMs = fullChargeGapMs(fullChargeEscalationStep)
        fullChargeEscalationStep++
        acquireChimeWakeLock(gapMs + 10_000L)
        val runnable = Runnable {
            fullChargeNextRunnable = null
            playFullChargeChimeOnce()
        }
        fullChargeNextRunnable = runnable
        handler.postDelayed(runnable, gapMs)
    }

    private fun acquireChimeWakeLock(timeoutMs: Long) {
        val pm = getSystemService(PowerManager::class.java) ?: return
        val wl = chimeWakeLock ?: pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "BatteryAlert:FullChargeChime",
        ).apply {
            setReferenceCounted(false)
            chimeWakeLock = this
        }
        try {
            wl.acquire(timeoutMs)
        } catch (e: Exception) {
            android.util.Log.w(TAG, "Unable to acquire chime wake lock", e)
        }
    }

    private fun releaseChimeWakeLock() {
        try {
            chimeWakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
    }

    private fun fullChargeGapMs(step: Int): Long {
        val scaled = FULL_CHARGE_INITIAL_GAP_MS * Math.pow(FULL_CHARGE_GAP_MULTIPLIER, step.toDouble())
        return scaled.toLong().coerceAtMost(FULL_CHARGE_MAX_GAP_MS)
    }

    private fun playSound(loop: Boolean) {
        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            resources.openRawResourceFd(if (loop) R.raw.alarm else R.raw.alarm_full).use { afd ->
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            mp.isLooping = loop
            mp.prepare()
            player = mp
            if (!loop) {
                mp.setOnCompletionListener {
                    if (player === it) {
                        releasePlayer()
                        scheduleNextFullChargeChime()
                    }
                }
            }
            mp.start()
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Failed to play alarm", e)
            player = null
            mp.release()
            output = null // Retry on the next battery broadcast.
        }
    }

    private fun cancelFullChargeSchedule() {
        fullChargeNextRunnable?.let { handler.removeCallbacks(it) }
        fullChargeNextRunnable = null
        releaseChimeWakeLock()
    }

    private fun releasePlayer() {
        try {
            player?.setOnCompletionListener(null)
            player?.stop()
        } catch (_: Exception) {
        } finally {
            player?.release()
            player = null
        }
    }

    private fun stopAllAlertFeedback() {
        releasePlayer()
        cancelFullChargeSchedule()
        if (output == AlertOutput.VIBRATION) AlarmVibrator.stop(this)
    }

    private fun setLowBatteryAlarmActive(active: Boolean) {
        prefs().edit()
            .putBoolean(NativeBatteryMonitorService.KEY_LOW_BATTERY_ALARM_ACTIVE, active)
            .apply()
    }

    private fun buildNotification(kind: String): android.app.Notification {
        val full = kind == KIND_FULL
        val level = NativeBatteryMonitorService.readBatteryPercent(this) ?: 0
        val body = if (full) FullChargeNotifier.fullChargeNotificationBody(this, prefs())
            else listOfNotNull(NativeBatteryMonitorService.forecast?.estimate?.range, "Rings until you plug in.").joinToString(". ")
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_battery_monitor)
            .setContentTitle(if (full) "$level%, unplug it" else "$level%, plug in now")
            .setContentText(body)
            .setColor(Color.parseColor(if (full) "#FFD33E" else "#FF6943"))
            .setColorized(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(openAppPendingIntent(this))
        val usual = USUAL_SNOOZE
        if (full) {
            builder.addAction(0, "Dismiss", dismissIntent(kind))
                .addAction(0, "Snooze ${snoozeLabel(usual)}", dismissIntent(kind, usual))
                .setDeleteIntent(dismissIntent(kind))
        } else {
            builder.addAction(0, "Snooze ${snoozeLabel(usual)}", dismissIntent(kind, usual))
            // Two longer choices; the rest are in the app.
            (SNOOZE_CHOICES.filter { it > usual }.take(2).ifEmpty { listOf(30) })
                .forEach { builder.addAction(0, snoozeLabel(it), dismissIntent(kind, it)) }
        }
        val nm = getSystemService(NotificationManager::class.java)
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !getSystemService(android.os.PowerManager::class.java).isInteractive
        if (locked && prefs().getBoolean(NativeBatteryMonitorService.KEY_LOCK_SCREEN, true) && (Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent())) {
            val screen = Intent(this, AlarmActivity::class.java)
                .putExtra(EXTRA_KIND, kind)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            builder.setFullScreenIntent(PendingIntent.getActivity(
                this, 17, screen, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ), true)
        }
        return builder.build()
    }

    private fun prefs() = getSharedPreferences(NativeBatteryMonitorService.PREFS_NAME, Context.MODE_PRIVATE)

    /** [minutes] 0 dismisses a full-charge alarm and snoozes a low battery alarm for the usual time. */
    private fun dismissIntent(kind: String, minutes: Int = 0): PendingIntent {
        val intent = Intent(this, BatteryAlertReceiver::class.java).apply {
            action = ACTION_DISMISS
            putExtra(EXTRA_KIND, kind)
            putExtra(EXTRA_MINUTES, minutes)
        }
        return PendingIntent.getBroadcast(
            this, (if (kind == KIND_FULL) 1000 else 2000) + minutes, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Battery Alert", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
    }

    override fun onDestroy() {
        sendBroadcast(Intent(AlarmActivity.CLOSED).setPackage(packageName))
        AlarmPreviewPlayer.alarmActive = false
        stopWatching?.invoke()
        fullChargeEscalationStep = 0
        stopAllAlertFeedback()
        setLowBatteryAlarmActive(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "NativeAlarmService"
        private const val CHANNEL_ID = "battery-alert-feedback-v2"
        const val NOTIF_ID = 9002
        internal const val ACTION_DISMISS = "com.anddev.batteryalert.DISMISS_ALARM"
        internal const val EXTRA_KIND = "kind"
        internal const val EXTRA_MINUTES = "minutes"
        const val KIND_LOW = "low"
        const val KIND_FULL = "full"

        /** First silence gap after the initial chime; each later gap × {@link #FULL_CHARGE_GAP_MULTIPLIER} (capped). */
        private const val FULL_CHARGE_INITIAL_GAP_MS = 8_000L
        private const val FULL_CHARGE_MAX_GAP_MS = 300_000L // 5 minutes
        private const val FULL_CHARGE_GAP_MULTIPLIER = 2.0

        /**
         * Answers the ringing alarm. [minutes] is how long to snooze it. With 0, a
         * full-charge alarm is dismissed and a low battery alarm snoozes for the usual time.
         */
        fun respond(context: Context, full: Boolean, minutes: Int = 0) {
            val prefs = context.getSharedPreferences(NativeBatteryMonitorService.PREFS_NAME, Context.MODE_PRIVATE)
            val length = minutes.coerceIn(0, 24 * 60) * 60_000L
            if (full) {
                if (!prefs.getBoolean(NativeBatteryMonitorService.KEY_FULL_CHARGE_ALARM_ACTIVE, false)) return
                val edit = prefs.edit().putBoolean(NativeBatteryMonitorService.KEY_FULL_CHARGE_ALARM_ACTIVE, false)
                if (length > 0) {
                    val until = System.currentTimeMillis() + length
                    edit.putLong(NativeBatteryMonitorService.KEY_FULL_SNOOZE_UNTIL, until).apply()
                    Wakeups.at(context, Wakeups.FULL_SNOOZE, until)
                } else {
                    edit.remove(NativeBatteryMonitorService.KEY_FULL_SNOOZE_UNTIL).apply()
                }
            } else {
                if (!prefs.getBoolean(NativeBatteryMonitorService.KEY_LOW_BATTERY_ALARM_ACTIVE, false)) return
                val until = System.currentTimeMillis() +
                    if (length > 0) length else USUAL_SNOOZE * 60_000L
                prefs.edit().putLong(NativeBatteryMonitorService.KEY_SNOOZE_UNTIL, until).apply()
                Wakeups.at(context, Wakeups.SNOOZE, until)
            }
            stop(context)
        }

        fun start(context: Context, kind: String = KIND_LOW) {
            try {
                androidx.core.content.ContextCompat.startForegroundService(
                    context,
                    Intent(context, NativeAlarmService::class.java).putExtra(EXTRA_KIND, kind),
                )
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Unable to start alarm service", e)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, NativeAlarmService::class.java))
        }
    }
}
