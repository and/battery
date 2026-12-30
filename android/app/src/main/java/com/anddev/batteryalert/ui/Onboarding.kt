package com.anddev.batteryalert.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.anddev.batteryalert.Alarms
import com.anddev.batteryalert.BatteryAccess
import com.anddev.batteryalert.FullChargeNotifier
import com.anddev.batteryalert.prefs
import kotlin.math.ceil
import kotlin.math.floor
import com.anddev.batteryalert.NativeBatteryMonitorService.Companion as Monitor

private class Step(val title: String, val body: String, val next: String, val other: String? = null)

private val steps = listOf(
    Step(
        "When should it ring?", "Drag the orange handle. The alarm keeps ringing until you plug in.",
        "Next", "Use defaults",
    ),
    Step(
        "Ring when charged too?", "So you know when to unplug. Drag the yellow handle to pick a level.",
        "Turn it on", "No charge alarm",
    ),
    Step(
        "When do you sleep?",
        "Drag the blue handles. A low battery waits until you wake up to ring. The charge alarm stays silent.", "Next",
    ),
    Step(
        "Allow notifications", "They tell you why the phone is ringing. Android will ask for your permission next.",
        "Continue", "Not now",
    ),
    Step(
        "Android may stop the alarm",
        "It can shut down battery monitoring during calls or music playback. Turn off battery optimisation for this app and the alarm keeps running.",
        "Keep it running", "Later",
    ),
)

/** First-run setup. Each answer is saved at once, so a restart keeps it. */
@Composable
internal fun Onboarding(alarms: Alarms, done: () -> Unit) {
    val activity = LocalActivity.current ?: return
    val prefs = activity.prefs
    val battery = rememberBattery()
    val pages = rememberSaveable {
        val allowed = Build.VERSION.SDK_INT < 33 ||
            activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ArrayList(setupSteps(allowed, BatteryAccess.unrestricted(activity)))
    }
    // Pages seen so far. "Use defaults" skips some, and Back must skip them too.
    var history by rememberSaveable { mutableStateOf(arrayListOf(0)) }
    val page = history.last()
    var low by rememberSaveable { mutableIntStateOf(prefs.getInt(Monitor.KEY_THRESHOLD, Monitor.DEFAULT_THRESHOLD)) }
    var target by rememberSaveable { mutableIntStateOf(FullChargeNotifier.target(prefs)) }
    var start by rememberSaveable { mutableIntStateOf(prefs.getInt(Monitor.KEY_QUIET_START, Monitor.DEFAULT_QUIET_START)) }
    var end by rememberSaveable { mutableIntStateOf(prefs.getInt(Monitor.KEY_QUIET_END, Monitor.DEFAULT_QUIET_END)) }
    var drag by remember { mutableStateOf<Int?>(null) }

    fun show(index: Int) {
        if (index >= pages.size) done() else history = ArrayList(history + pages[index])
    }
    fun following() = pages.indexOf(page) + 1
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { show(following()) }
    val exemption = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { show(following()) }

    fun advance(other: Boolean = false) {
        when (page) {
            0 -> {
                if (other) {
                    low = Monitor.DEFAULT_THRESHOLD
                    target = 100
                    start = Monitor.DEFAULT_QUIET_START
                    end = Monitor.DEFAULT_QUIET_END
                    alarms.setTarget(target)
                    alarms.setQuietHours(start, end)
                    alarms.setFullCharge(false)
                }
                alarms.setThreshold(low)
                if (other) return show(3)
            }
            1 -> {
                alarms.setTarget(target)
                alarms.setFullCharge(!other)
            }
            2 -> alarms.setQuietHours(start, end)
            3 -> if (!other && Build.VERSION.SDK_INT >= 33) return permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            4 -> if (!other) try {
                return exemption.launch(BatteryAccess.request(activity))
            } catch (_: android.content.ActivityNotFoundException) {
            }
        }
        show(following())
    }
    fun back() {
        if (history.size > 1) history = ArrayList(history.dropLast(1))
    }
    BackHandler(enabled = history.size > 1) { back() }
    val swiped by rememberUpdatedState { left: Boolean ->
        if (!left) back() else if (following() < pages.size) advance()
    }

    val step = steps[page]
    val color = if (page == 2) Paper else Ink
    val background = listOf(Paper, Yellow, Night, Orange, Paper)[page]
    val charge = page == 1
    val selected = drag ?: if (charge) target else low
    fun set(level: Int) = if (charge) target = level else low = level
    fun choose() = pickLevel(activity, charge, selected) { set(it) }
    fun chooseTime(isStart: Boolean) =
        pickTime(activity, if (isStart) start else end) { if (isStart) start = it else end = it }

    SystemIcons(dark = page != 2)
    BoxWithConstraints(
        Modifier.fillMaxSize().background(background).pointerInput(Unit) {
            var distance = 0f
            detectHorizontalDragGestures(
                onDragStart = { distance = 0f },
                onDragEnd = { if (kotlin.math.abs(distance) >= 70.dp.toPx()) swiped(distance < 0) },
            ) { _, amount -> distance += amount }
        },
    ) {
        val insets = screenInsets()
        val available = maxHeight - insets.calculateTopPadding() - insets.calculateBottomPadding()
        val bar = (available - 54.dp).coerceAtLeast(1.dp)
        val compact = available < 680.dp
        val width = maxWidth.value
        val big = minOf(width * 0.134f, available.value * 0.071f)
        val body = if (compact) 15f else 18f
        Row(Modifier.fillMaxSize().padding(insets)) {
            val side = if (compact) 14.dp else 19.dp
            Column(
                (if (page == 3) Modifier.fillMaxWidth() else Modifier.width((width.dp - side * 2) * 0.65f + side * 2)).fillMaxHeight()
                    .padding(side, if (compact) 10.dp else 28.dp, side, if (compact) 6.dp else 16.dp),
            ) {
                Label("${pages.indexOf(page) + 1} of ${pages.size}", body, color, font = Font.BOLD)
                Label(
                    step.title, if (page == 3) big * 1.25f else big, color,
                    Modifier.padding(vertical = if (compact) 10.dp else 20.dp).semantics { heading() }, Font.NARROW, 1.1f,
                    lineHeight = big * if (page == 3) 1.27f else 1.02f,
                )
                Label(step.body, body, color, maxScale = 1.14f)
                Column(Modifier.weight(1f), Arrangement.Center) {
                    when (page) {
                        0, 1 -> {
                            Row(Modifier.tap("Choose ${if (charge) "full charge" else "low battery"} level") { choose() }) {
                                Label("$selected", minOf(available.value * 0.132f, width * 0.24f), color, font = Font.NARROW, maxScale = 1f)
                                Label("%", big * 0.72f, color, font = Font.NARROW, maxScale = 1f)
                            }
                            if (page == 0) HoursLeft(battery, selected, body, compact)
                        }
                        2 -> for (isStart in listOf(true, false)) Column(Modifier.padding(vertical = 6.dp).tap { chooseTime(isStart) }) {
                            Label(if (isStart) "From" else "To", body, color, font = Font.BOLD)
                            Label(
                                clock(if (isStart) start else end), minOf(width * 0.165f, available.value * 0.09f), color,
                                Modifier.drawBehind { drawRect(Color(0xFF8DA4B3), Offset(0f, size.height), Size(size.width, 2.dp.toPx())) },
                                Font.NARROW, 1f, 1,
                            )
                        }
                        3 -> Bell()
                    }
                }
                MainButton(
                    step.next, color, if (page == 2) Ink else Paper, { advance() },
                    Modifier.fillMaxWidth(), if (compact) 54.dp else 70.dp, body,
                )
                step.other?.let {
                    Box(Modifier.fillMaxWidth().tap { advance(other = true) }.height(48.dp), Alignment.Center) {
                        Label(it, body, color, font = Font.BOLD, underline = true)
                    }
                }
            }
            val column = Modifier.weight(1f).padding(top = 30.dp)
            if (page == 2) SleepColumn(start, end, bar, column, { s, e -> start = s; end = e }, ::chooseTime)
            else if (page != 3) BatteryColumn(
                bar, if (charge) selected else battery.level, if (charge) Color(0xFFE3AA00) else Blue, Ink,
                if (charge) Color(0xFFF7C728) else Color(0xFFCCD3D5), column, lowFill = if (page == 0) selected else null,
            ) {
                if (page <= 1) androidx.compose.runtime.key(page) {
                    BatteryHandle(charge, if (charge) target else low, bar, Ink, ::set, ::choose) { drag = it }
                }
            }
        }
    }
}

/** How long the battery would last from the chosen level, by Android's own estimate. */
@Composable
private fun HoursLeft(battery: Battery, selected: Int, body: Float, compact: Boolean) {
    if (battery.charging || battery.level == 0 || Build.VERSION.SDK_INT < 31) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val minutes = remember(battery) {
        context.getSystemService(PowerManager::class.java).batteryDischargePrediction?.toMinutes()
    }?.takeIf { it > 0 } ?: return
    val hours = minutes.toDouble() * selected / battery.level / 60
    Label(
        if (hours < 1) "Less than an hour left"
        else "${floor(hours * 0.8).toInt().coerceAtLeast(1)} to ${ceil(hours * 1.2).toInt()} hours left",
        body, Ink, font = Font.BOLD,
    )
    Label(
        "Only an estimate. It may be wrong, and changes with how you use your phone.", if (compact) 12f else 14f, Ink,
    )
}

@Composable
private fun Bell() = Box(
    Modifier.size(134.dp, 157.dp).drawBehind {
        val u = 1.dp.toPx()
        drawRect(Ink, Offset(59 * u, 0f), Size(16 * u, 16 * u))
        val top = CornerRadius(50 * u)
        val bottom = CornerRadius(21 * u)
        drawPath(Path().apply {
            addRoundRect(RoundRect(17 * u, 16 * u, 117 * u, 113 * u, topLeftCornerRadius = top, topRightCornerRadius = top))
        }, Ink)
        // Drawn apart, and overlapping, so no seam shows.
        drawPath(Path().apply {
            moveTo(17 * u, 112 * u)
            lineTo(117 * u, 112 * u)
            lineTo(134 * u, 129 * u)
            lineTo(0f, 129 * u)
            close()
            addRoundRect(RoundRect(46 * u, 136 * u, 88 * u, 157 * u, bottomRightCornerRadius = bottom, bottomLeftCornerRadius = bottom))
        }, Ink)
    },
)
