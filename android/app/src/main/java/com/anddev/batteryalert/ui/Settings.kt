package com.anddev.batteryalert.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.anddev.batteryalert.Alarms
import com.anddev.batteryalert.BatteryAccess
import com.anddev.batteryalert.BuildConfig
import com.anddev.batteryalert.FullScreenAccess
import com.anddev.batteryalert.prefs
import com.anddev.batteryalert.NativeBatteryMonitorService.Companion as Monitor

private class Option(val key: String, val default: Boolean, val name: String, val hint: String)

private val options = listOf(
    Option(Monitor.KEY_AUTO_RESUME, true, "Turn low battery alarm back on", "Once charge passes ${Monitor.RESUME_LEVEL}%."),
    Option(Monitor.KEY_EARLY_WARNING, false, "2-hour warning", "Ring when about 2 hours of battery are left."),
    Option(Monitor.KEY_LOCK_SCREEN, true, "Show alarm on lock screen", "Full screen when the phone is locked."),
)

@Composable
internal fun Settings(alarms: Alarms, close: () -> Unit) {
    val c = palette()
    val prefs = LocalContext.current.prefs
    TitledPage("Settings", "Done", "Close settings", close) {
        Column(Modifier.padding(top = 10.dp).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            for (option in options) {
                var on by remember { mutableStateOf(prefs.getBoolean(option.key, option.default)) }
                Setting(option.name, option.hint) {
                    Toggle(on, option.name) {
                        on = it
                        alarms.setOption(option.key, it)
                    }
                }
            }
            FullScreenUse()
            BackgroundUse()
            Label(
                "Battery Alert ${BuildConfig.VERSION_NAME}", 13f, c.text,
                Modifier.fillMaxWidth().rule().padding(top = 14.dp).alpha(0.6f),
            )
        }
    }
}

@Composable
private fun Modifier.rule(): Modifier {
    val color = palette().rule
    return drawBehind { drawRect(color, Offset.Zero, Size(size.width, 1.dp.toPx())) }
}

/** A setting's name stands out. Its hint is small and dim. */
@Composable
private fun Setting(name: String, hint: String, control: @Composable RowScope.() -> Unit) {
    val c = palette()
    Column(Modifier.fillMaxWidth().rule().padding(top = 8.dp, bottom = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 46.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(name, 19f, c.text, Modifier.weight(1f), Font.BOLD, 1.15f)
            control()
        }
        Label(hint, 13f, c.text, Modifier.alpha(0.6f), lineHeight = 17f)
    }
}

/** Only shown while Android blocks the full-screen alarm. Phones may do so on Play installs. */
@Composable
private fun FullScreenUse() {
    val c = palette()
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(FullScreenAccess.allowed(context)) }
    // Android's settings change this outside the app.
    WhileVisible(Unit) { allowed = FullScreenAccess.allowed(context) }
    if (allowed) return
    Setting("Full-screen alarm", "Blocked by Android. A locked phone shows only a notification.") {
        Pill(
            "Allow", { FullScreenAccess.openSettings(context) }, label = "Allow full-screen alarm in Android settings",
            height = 42.dp, size = 19f, color = c.red, border = c.red, borderWidth = 2.dp,
        )
    }
}

/** Whether Android lets the app run freely, with a button that fixes it. */
@Composable
private fun BackgroundUse() {
    val c = palette()
    val context = LocalContext.current
    var blocked by remember { mutableStateOf(BatteryAccess.restricted(context)) }
    var on by remember { mutableStateOf(!blocked && BatteryAccess.unrestricted(context)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    // Android's settings change this outside the app.
    WhileVisible(Unit) {
        blocked = BatteryAccess.restricted(context)
        on = !blocked && BatteryAccess.unrestricted(context)
    }
    val popup = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    Setting(
        "Unrestricted battery use",
        when {
            blocked -> "Blocked. Allow background usage, then choose Unrestricted."
            on || !asked -> "Without it, Android may delay or stop alarms."
            else -> "Next, tap Allow background usage, then Unrestricted."
        },
    ) {
        Pill(
            if (on) "On" else if (blocked || asked) "Change" else "Turn on",
            onClick = {
                // Android's one-tap pop-up works once. After that, or when background use
                // is blocked, only the battery page in Android's settings can change it.
                if (on || blocked || asked) BatteryAccess.openSettings(context)
                else {
                    asked = true
                    try {
                        popup.launch(BatteryAccess.request(context))
                    } catch (_: android.content.ActivityNotFoundException) {
                        BatteryAccess.openSettings(context)
                    }
                }
            },
            label = if (on) "Unrestricted battery use is on. Open battery settings" else "Turn on unrestricted battery use",
            height = 42.dp, size = 19f, color = if (on) c.green else c.red,
            border = if (on) null else c.red, borderWidth = 2.dp, padding = if (on) 4.dp else 13.dp,
        )
    }
}
