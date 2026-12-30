package com.anddev.batteryalert.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.anddev.batteryalert.Alarms
import kotlinx.coroutines.delay

/** Lengths for the app-wide snooze, in minutes. */
private val SNOOZE_ALL = listOf(
    15 to "15 min", 30 to "30 min", 60 to "1 hour", 120 to "2 hours", 240 to "4 hours", 480 to "8 hours", 1440 to "24 hours",
)

/** A page with a big title, and a button on the right that closes it. */
@Composable
internal fun TitledPage(title: String, close: String, closeLabel: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    val c = palette()
    BackHandler(onBack = onClose)
    SystemIcons(dark = !c.dark)
    Column(Modifier.fillMaxSize().background(c.background).padding(screenInsets()).padding(horizontal = 18.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(title, 52f, c.text, Modifier.semantics { heading() }, Font.NARROW, 1f)
            Pill(close, onClose, label = closeLabel, height = 42.dp, size = 19f)
        }
        content()
    }
}

/**
 * How long to snooze every alarm. With no choice, the first length is taken after a
 * short countdown, so one tap on Snooze all is enough.
 */
@Composable
internal fun SnoozePicker(close: () -> Unit, pick: (Int) -> Unit) {
    val c = palette()
    var left by remember { mutableIntStateOf(5) }
    val picked by rememberUpdatedState(pick)
    LaunchedEffect(Unit) {
        while (left > 0) {
            delay(1000)
            left--
        }
        picked(SNOOZE_ALL.first().first)
    }
    TitledPage("Snooze all", "Cancel", "Cancel", close) {
        Label(
            "No alarm rings for this long. Picks ${SNOOZE_ALL.first().second} in $left s.", 13f, c.text,
            Modifier.alpha(0.6f).padding(bottom = 14.dp),
        )
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), Arrangement.spacedBy(10.dp)) {
            SNOOZE_ALL.forEachIndexed { i, (minutes, name) ->
                // The first length is the one the countdown will take.
                val first = i == 0
                Row(
                    Modifier.tap { pick(minutes) }.fillMaxWidth().height(68.dp)
                        .border(if (first) 3.dp else 1.5.dp, if (first) c.text else c.control, CircleShape)
                        .padding(horizontal = 27.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label(name, 24f, c.text, font = Font.BOLD, maxScale = 1.15f)
                    if (first) Label("$left s", 17f, c.text, Modifier.alpha(0.7f), maxScale = 1f)
                }
            }
        }
    }
}

/** Shown while every alarm is snoozed: when they return, more time, or the way back. */
@Composable
internal fun SnoozedPage(alarms: Alarms, s: AlarmState, b: Battery) {
    val c = palette()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    WhileVisible(Unit) { now = System.currentTimeMillis() }
    val left = (s.pausedUntil - now).coerceAtLeast(0)
    val share = if (s.pauseMinutes > 0) (left / (s.pauseMinutes * 60_000f)).coerceIn(0f, 1f) else 1f
    // Near the low battery level the battery lines stop being faint and take the red
    // shade of the big number, so a snooze cannot hide a battery that is running out.
    val red = redness(b.level, s.threshold)
    val tint = lerp(c.text, c.red, red)
    fun faint(alpha: Float) = Modifier.alpha(if (red > 0) 1f else alpha)

    SystemIcons(dark = !c.dark)
    BoxWithConstraints(Modifier.fillMaxSize().background(c.background).padding(screenInsets())) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
                .padding(horizontal = 28.dp, vertical = 16.dp),
            Arrangement.Center, Alignment.CenterHorizontally,
        ) {
            Label("Alarms snoozed", 48f, c.text, Modifier.fillMaxWidth().semantics { heading() }, Font.NARROW, 1f, 1, 0.5f, TextAlign.Center)
            Label(
                "Back on at ${clockAt(s.pausedUntil)}, in ${timeLeft(left)}", 16f, c.text,
                Modifier.padding(top = 10.dp).alpha(0.7f), align = TextAlign.Center,
            )
            // Shrinks like a countdown. Empty means alarms are back.
            Box(Modifier.padding(top = 20.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(c.control)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(share).background(c.text, CircleShape))
            }
            MainButton("Resume now", c.text, c.background, alarms::resumeAll, Modifier.padding(top = 32.dp).fillMaxWidth())
            Label("Snooze longer", 14f, c.text, Modifier.padding(top = 20.dp).alpha(0.6f))
            Row(Modifier.padding(top = 8.dp, bottom = 32.dp), Arrangement.spacedBy(8.dp)) {
                for ((minutes, text, spoken) in listOf(
                    Triple(15, "+15 min", "Snooze 15 minutes longer"), Triple(60, "+1 hr", "Snooze 1 hour longer"),
                )) {
                    val fits = left + minutes * 60_000L <= Alarms.MAX_SNOOZE_MS
                    Pill(
                        text, { alarms.extendSnooze(minutes) }, Modifier.weight(1f).alpha(if (fits) 1f else 0.35f),
                        spoken, fits, 48.dp, borderWidth = 1.dp,
                    )
                }
            }
            Row(
                faint(0.6f).clearAndSetSemantics { contentDescription = "Battery ${b.level}%" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(44.dp, 24.dp).border(2.dp, tint, RoundedCornerShape(6.dp)).padding(4.dp)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(b.level / 100f).background(tint, RoundedCornerShape(2.dp)))
                }
                Box(
                    Modifier.padding(start = 1.dp, end = 10.dp).size(3.dp, 10.dp)
                        .background(tint, RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp)),
                )
                Label("${b.level}%", 34f, tint, font = Font.NARROW, maxScale = 1f)
            }
            Label(homeText(s, b).batteryLine, 18f, tint, Modifier.padding(top = 6.dp).then(faint(0.9f)), align = TextAlign.Center)
        }
    }
}
