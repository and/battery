package com.anddev.batteryalert

import android.app.Activity
import android.content.*
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import androidx.core.content.ContextCompat
import com.anddev.batteryalert.NativeBatteryMonitorService.Companion as Monitor

/** Lock-screen surface only. Never exposes settings over the keyguard. */
class AlarmActivity : Activity() {
    companion object { const val CLOSED = "com.anddev.batteryalert.ALARM_CLOSED" }

    private val close = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ContextCompat.registerReceiver(this, close, IntentFilter(CLOSED), ContextCompat.RECEIVER_NOT_EXPORTED)
        if (!AlarmPreviewPlayer.alarmActive) return finish()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (android.os.Build.VERSION.SDK_INT < 27) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) { /* Require Dismiss/Snooze or plug/unplug to close */ }
        }
        val prefs = getSharedPreferences(Monitor.PREFS_NAME, MODE_PRIVATE)
        val full = intent?.getStringExtra(NativeAlarmService.EXTRA_KIND)
            ?.let { it == NativeAlarmService.KIND_FULL }
            ?: prefs.getBoolean(Monitor.KEY_FULL_CHARGE_ALARM_ACTIVE, false)
        val level = Monitor.readBatteryPercent(this) ?: 0
        val ink = Color.parseColor("#14181A")
        val app = application as MainApplication
        val density = resources.displayMetrics.density
        fun dp(n: Int) = (density * n).toInt()
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor(if (full) "#FFD33E" else "#FF6943"))
            fitsSystemWindows = true
        }
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(column, FrameLayout.LayoutParams(-1, -1).apply { setMargins(dp(20), dp(28), 0, 0) })
        fun label(value: String, size: Float) {
            column.addView(TextView(this).apply {
                text = value
                typeface = if (size > 24) app.archivo(900, 62.5f) else app.archivo(500)
                textSize = size
                setTextColor(ink)
                includeFontPadding = false
            })
        }
        label("$level%", if (level == 100) 94f else 112f)
        label(if (full) "Unplug it" else "Plug in\nnow", 52f)
        label(if (full) FullChargeNotifier.fullChargeNotificationBody(this, prefs)
            else listOfNotNull(Monitor.forecast?.estimate?.range, "The alarm stops when\nyou plug in.").joinToString("\n"), 17f)
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0x18000000)
            addView(Space(context), LinearLayout.LayoutParams(-1, 0, (100-level).toFloat()))
            addView(FrameLayout(context).apply { setBackgroundColor(0x33000000) },
                LinearLayout.LayoutParams(-1, 0, level.toFloat()))
        }
        root.addView(bar, FrameLayout.LayoutParams(resources.displayMetrics.widthPixels / 3, -1, Gravity.END))
        val usual = USUAL_SNOOZE
        // Other snooze lengths, above the main button.
        val choices = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        (if (full) SNOOZE_CHOICES else SNOOZE_CHOICES - usual).forEachIndexed { i, minutes ->
            choices.addView(Button(this).apply {
                text = snoozeLabel(minutes)
                contentDescription = "Snooze ${durationLabel(minutes)}"
                isAllCaps = false
                typeface = app.archivo(700)
                textSize = 15f
                setTextColor(ink)
                setPadding(0, 0, 0, 0)
                minWidth = 0
                minimumWidth = 0
                stateListAnimator = null
                background = GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(2), ink)
                    cornerRadius = dp(26).toFloat()
                }
                setOnClickListener {
                    NativeAlarmService.respond(this@AlarmActivity, full, minutes)
                    finish()
                }
            }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { if (i > 0) marginStart = dp(6) })
        }
        root.addView(choices, FrameLayout.LayoutParams(-1, dp(52), Gravity.BOTTOM).apply {
            setMargins(dp(20), 0, dp(20), dp(124))
        })
        root.addView(TextView(this).apply {
            text = if (full) "Or snooze for" else "Or snooze longer"
            typeface = app.archivo(500)
            textSize = 15f
            setTextColor(ink)
        }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM).apply {
            setMargins(dp(20), 0, dp(20), dp(184))
        })
        root.addView(Button(this).apply {
            text = if (full) "Dismiss" else "Snooze ${snoozeLabel(usual)}"
            isAllCaps = false
            typeface = app.archivo(700)
            textSize = 22f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(ink); cornerRadius = dp(48).toFloat() }
            setOnClickListener {
                NativeAlarmService.respond(this@AlarmActivity, full)
                finish()
            }
        }, FrameLayout.LayoutParams(-1, dp(80), Gravity.BOTTOM).apply {
            setMargins(dp(20), 0, dp(20), dp(30))
        })
        setContentView(root)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Require Dismiss/Snooze or plug/unplug to close.
    }

    override fun onDestroy() {
        unregisterReceiver(close)
        super.onDestroy()
    }
}
