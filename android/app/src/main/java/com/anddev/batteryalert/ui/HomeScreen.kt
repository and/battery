package com.anddev.batteryalert.ui

import android.app.Activity
import android.app.AlertDialog
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anddev.batteryalert.AlarmPreviewPlayer
import com.anddev.batteryalert.Alarms
import com.anddev.batteryalert.BatteryAccess
import com.anddev.batteryalert.BuildConfig
import com.anddev.batteryalert.LegacySettings
import com.anddev.batteryalert.SNOOZE_CHOICES
import com.anddev.batteryalert.USUAL_SNOOZE
import com.anddev.batteryalert.durationLabel
import com.anddev.batteryalert.prefs
import com.anddev.batteryalert.snoozeLabel
import kotlinx.coroutines.delay
import com.anddev.batteryalert.NativeBatteryMonitorService.Companion as Monitor

private enum class Page { HOME, SETTINGS, SNOOZE }

@Composable
internal fun HomeScreen(alarms: Alarms) {
    val battery = rememberBattery()
    val state = rememberAlarms(battery)
    var page by rememberSaveable { mutableStateOf(Page.HOME) }
    AskNothingPhones()
    when {
        // A ringing alarm comes before any other page.
        state.ringing -> Home(alarms, state, battery) { page = it }
        page == Page.SETTINGS -> Settings(alarms) { page = Page.HOME }
        page == Page.SNOOZE -> SnoozePicker({ page = Page.HOME }) { alarms.snoozeAll(it); page = Page.HOME }
        state.pausedUntil > 0 -> SnoozedPage(alarms, state, battery)
        else -> Home(alarms, state, battery) { page = it }
    }
}

/** Nothing phones can block background use by default. Asks once. */
@Composable
private fun AskNothingPhones() {
    val activity = LocalActivity.current ?: return
    LaunchedEffect(Unit) {
        val prefs = activity.prefs
        if (!Build.MANUFACTURER.equals("nothing", true) || !BatteryAccess.restricted(activity) ||
            prefs.getBoolean(LegacySettings.NOTHING_ASKED, false)
        ) return@LaunchedEffect
        prefs.edit().putBoolean(LegacySettings.NOTHING_ASKED, true).apply()
        AlertDialog.Builder(activity)
            .setTitle("Allow background activity")
            .setMessage("Set Battery use to Unrestricted so alarms can run reliably.")
            .setNegativeButton("Later", null)
            .setPositiveButton("Open battery settings") { _, _ -> BatteryAccess.openSettings(activity) }
            .show()
    }
}

/** Sizes that depend on the space the screen has. */
private class Fit(val width: Dp, val height: Dp) {
    val compact = height < 665.dp
    val small = height < 565.dp
    val landscape = width > height
    val row = if (small) 34.dp else 42.dp
    val button = if (small) 34.dp else 40.dp
    val body = if (compact) 14f else 16f
    val title = if (width < 350.dp) 16f else if (compact) 17f else 19f
}

@Composable
private fun Home(alarms: Alarms, s: AlarmState, b: Battery, open: (Page) -> Unit) {
    val c = palette()
    val activity = LocalActivity.current
    val background = if (s.fullRinging) Yellow else if (s.lowRinging) Orange else c.background
    val color = if (s.ringing) Ink else c.text
    val fill = when {
        s.fullRinging -> Color(0xFFE2A900)
        s.lowRinging -> Color(0xFFD73C13)
        b.charging -> Yellow
        b.level <= s.threshold -> Orange
        else -> if (c.dark) DeepBlue else Blue
    }
    SystemIcons(dark = !c.dark || s.ringing)
    var preview by remember { mutableStateOf<Boolean?>(null) }
    Previews(preview, s.alarmActive) { preview = null }
    var drag by remember { mutableStateOf<Int?>(null) }

    fun change(charge: Boolean, level: Int) = if (charge) alarms.setTarget(level) else alarms.setThreshold(level)
    fun pick(charge: Boolean) {
        activity?.let { pickLevel(it, charge, if (charge) s.target else s.threshold) { level -> change(charge, level) } }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(background)) {
        val insets = screenInsets()
        val available = maxHeight - insets.calculateTopPadding() - insets.calculateBottomPadding()
        val fit = Fit(maxWidth, available)
        val gear = (if (fit.compact) 4.dp else 14.dp) + fit.button
        val bar = (available - 46.dp - gear).coerceAtLeast(1.dp)
        Row(Modifier.fillMaxSize().padding(insets)) {
            val side = if (fit.compact) 12.dp else 18.dp
            // The shares apply to the space left after the padding.
            val space = Modifier.width((fit.width - side * 2) * 0.65f + side * 2).fillMaxHeight()
                .padding(side, if (fit.compact) 4.dp else 14.dp, side, if (fit.compact) 8.dp else 18.dp)
            val info = @Composable { modifier: Modifier -> Info(s, b, fit, color, modifier) { open(Page.SNOOZE) } }
            val controls = @Composable { modifier: Modifier ->
                Column(modifier) {
                    if (s.ringing) Respond(alarms, s.fullRinging, fit)
                    else {
                        for (charge in listOf(true, false)) AlarmRow(
                            charge, s, fit, preview == charge,
                            onToggle = { if (charge) alarms.setFullCharge(it) else alarms.setMonitoring(it) },
                            onPick = { pick(charge) },
                            onPreview = { preview = if (preview == charge) null else charge },
                        )
                        QuietRow(alarms, s, fit, activity)
                    }
                }
            }
            if (fit.landscape) Row(space) {
                info(Modifier.weight(1f))
                controls(Modifier.weight(1f).align(Alignment.Bottom))
            } else Column(space) {
                info(Modifier.weight(1f))
                controls(Modifier.fillMaxWidth())
            }
            Column(Modifier.weight(1f)) {
                Row(
                    Modifier.fillMaxWidth().height(gear).padding(end = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    if (!s.ringing) {
                        Box(Modifier.height(fit.button), contentAlignment = Alignment.Center) {
                            Label("v${BuildConfig.VERSION_NAME}", 13f, color, Modifier.alpha(0.5f), maxScale = 1f, lines = 1)
                        }
                        Box(
                            Modifier.tap("Settings") { open(Page.SETTINGS) }.size(fit.button).border(1.25.dp, c.control, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Label("\u2699\uFE0E", 22f, color, maxScale = 1f) }
                    }
                }
                val lineAt = { percent: Int -> if (fill == Yellow && percent <= b.level) Ink else color }
                BatteryColumn(
                    bar, b.level, fill, color,
                    background = if (s.fullRinging) Color(0xFFF7C728) else if (s.lowRinging) Color(0xFFF4562E) else c.column,
                    modifier = Modifier.padding(top = 22.dp), lineAt = lineAt,
                    charging = b.charging && !s.ringing,
                ) {
                    if (!s.ringing) for (charge in listOf(true, false)) if (if (charge) s.fullOn else s.lowOn) {
                        val value = if (charge) s.target else s.threshold
                        val shown = drag?.takeIf { if (charge) it >= 60 else it <= 50 } ?: value
                        BatteryHandle(charge, value, bar, lineAt(shown), { change(charge, it) }, { pick(charge) }) { drag = it }
                    }
                }
            }
        }
    }
}

/** Plays the chosen sample for three seconds. [which] is true for the charge alarm. */
@Composable
private fun Previews(which: Boolean?, alarmActive: Boolean, done: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(which, alarmActive) {
        if (which == null) return@LaunchedEffect
        if (!alarmActive) delay(3000)
        done()
    }
    DisposableEffect(which) {
        if (which != null) AlarmPreviewPlayer.play(context, which)
        onDispose { if (which != null) AlarmPreviewPlayer.stop() }
    }
}

@Composable
private fun Info(s: AlarmState, b: Battery, fit: Fit, color: Color, modifier: Modifier, snooze: () -> Unit) {
    val c = palette()
    val text = homeText(s, b)
    val number = if (s.ringing) Ink else lerp(color, c.red, redness(b.level, s.threshold))
    val size = minOf(
        fit.width.value * (if (b.level == 100) 0.275f else 0.35f),
        fit.height.value * (if (fit.small) 0.14f else 0.175f), 160f,
    )
    Column(modifier) {
        if (!s.ringing) Pill("Snooze all", snooze, Modifier.padding(bottom = 4.dp), height = fit.button)
        Row {
            Label("${b.level}", size, number, font = Font.NARROW, maxScale = 1f)
            Label("%", size * 0.39f, number, Modifier.padding(top = (size * 0.06f).dp), Font.NARROW, 1f)
        }
        val estimate = text.headline == text.remaining
        val headline = when {
            s.ringing -> minOf(fit.width.value * 0.146f, fit.height.value * 0.1f)
            fit.small -> 17f
            fit.compact -> 20f
            else -> 23f
        }
        Label(
            text.headline, headline, color, font = if (s.ringing) Font.NARROW else Font.BOLD,
            lines = if (estimate) 1 else 3, minFit = 0.6f,
        )
        if (text.detail.isNotEmpty()) Label(text.detail, fit.body, color, Modifier.padding(top = 5.dp))
        if (!estimate && (s.range != null || !s.ringing)) Label(
            text.remaining, fit.body, color, Modifier.padding(top = 5.dp), maxScale = 1.15f, lines = 1, minFit = 0.6f,
        )
        if (!fit.small) s.until?.let { Label(it, fit.body, color) }
        s.notice?.let { Label(it, 14f, color, font = Font.BOLD) }
    }
}

private fun Modifier.topRule(color: Color) = drawBehind { drawRect(color, Offset.Zero, Size(size.width, 1.dp.toPx())) }

@Composable
private fun Across(height: Dp, modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().heightIn(min = height),
    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, content = content,
)

@Composable
private fun AlarmRow(
    charge: Boolean, s: AlarmState, fit: Fit, previewing: Boolean,
    onToggle: (Boolean) -> Unit, onPick: () -> Unit, onPreview: () -> Unit,
) {
    val c = palette()
    val on = if (charge) s.fullOn else s.lowOn
    val name = if (charge) "Full charge alarm" else "Low battery"
    val kind = if (charge) "full charge" else "low battery"
    Column(Modifier.topRule(c.rule).padding(vertical = if (fit.compact) 2.dp else 7.dp)) {
        Across(fit.row) {
            Label(name, fit.title, c.text, Modifier.weight(1f).padding(end = 6.dp), Font.BOLD, 1.15f, 1, 0.6f)
            Toggle(on, if (charge) name else "Low battery alarm", alarm = true, onChange = onToggle)
        }
        Across(fit.row) {
            Box(
                Modifier.weight(1f).tap("Choose $kind alarm level", enabled = on, onClick = onPick).heightIn(min = fit.row),
                contentAlignment = Alignment.CenterStart,
            ) {
                Label(
                    if (on) "Rings at ${if (charge) s.target else s.threshold}%"
                    else if (!charge && s.autoResume) "Off until ${Monitor.RESUME_LEVEL}%" else "Off",
                    fit.body, if (on) c.green else c.red, font = if (on) Font.REGULAR else Font.BOLD,
                    maxScale = 1.15f, lines = 1, minFit = 0.6f,
                )
            }
            Pill(
                if (previewing) "■  Stop" else "▶  Play", onPreview, Modifier.alpha(if (s.alarmActive) 0.4f else 1f),
                label = if (previewing) "Stop preview" else "Preview $kind alarm", enabled = !s.alarmActive, height = fit.button,
            )
        }
    }
}

@Composable
private fun QuietRow(alarms: Alarms, s: AlarmState, fit: Fit, activity: Activity?) {
    val c = palette()
    Column(Modifier.topRule(c.rule).padding(top = if (fit.compact) 2.dp else 6.dp)) {
        Across(fit.row) {
            Label("Quiet hours", fit.title, c.text, font = Font.BOLD, lines = 1)
            Toggle(s.quietOn, "Quiet hours") { alarms.setOption(Monitor.KEY_QUIET_ENABLED, it) }
        }
        Across(fit.row, Modifier.alpha(if (s.quietOn) 1f else 0.45f)) {
            @Composable
            fun Time(isStart: Boolean) {
                val value = if (isStart) s.quietStart else s.quietEnd
                Label(
                    clock(value), minOf(if (fit.landscape) 24f else 40f, fit.width.value * 0.093f), c.text,
                    Modifier.tap("Quiet hours ${if (isStart) "start" else "end"} ${clock(value)}") {
                        activity?.let {
                            pickTime(it, value) { time ->
                                if (isStart) alarms.setQuietHours(time, s.quietEnd) else alarms.setQuietHours(s.quietStart, time)
                            }
                        }
                    }.drawBehind { drawRect(c.control, Offset(0f, size.height), Size(size.width, 1.25.dp.toPx())) },
                    font = Font.NARROW, maxScale = 1f, lines = 1,
                )
            }
            Time(true)
            Label("to", fit.body, c.text)
            Time(false)
        }
    }
}

/** What to do about a ringing alarm. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Respond(alarms: Alarms, full: Boolean, fit: Fit) {
    Label(if (full) "Or snooze for" else "Or snooze longer", fit.body, Ink)
    FlowRow(
        Modifier.padding(top = 6.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (minutes in if (full) SNOOZE_CHOICES else SNOOZE_CHOICES - USUAL_SNOOZE) Pill(
            snoozeLabel(minutes), { alarms.respond(full, minutes) }, label = "Snooze ${durationLabel(minutes)}",
            height = 44.dp, size = 15f, color = Ink, border = Ink, borderWidth = 2.dp, padding = 12.dp,
        )
    }
    MainButton(
        if (full) "Dismiss" else "Snooze ${snoozeLabel(USUAL_SNOOZE)}", Ink, Color.White,
        { alarms.respond(full) }, Modifier.fillMaxWidth(),
    )
}
