package com.anddev.batteryalert.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

private fun DrawScope.cap(color: Color) {
    val width = size.width * 0.42f
    val left = (size.width - width) / 2
    val corner = CornerRadius(5.dp.toPx())
    drawPath(Path().apply {
        addRoundRect(RoundRect(left, -14.dp.toPx(), left + width, 0f, topLeftCornerRadius = corner, topRightCornerRadius = corner))
    }, color)
}

private fun DrawScope.bolt() {
    val s = minOf(94.dp.toPx(), size.height * 0.17f)
    val x = (size.width - s * 0.6f) / 2
    val y = (size.height - s) / 2
    fun triangle(vararg points: Pair<Float, Float>) = drawPath(Path().apply {
        points.forEachIndexed { i, (px, py) ->
            if (i == 0) moveTo(x + px * s, y + py * s) else lineTo(x + px * s, y + py * s)
        }
        close()
    }, Color(0xFFBF8000))
    triangle(0.42f to 0f, 0.42f to 0.59f, 0f to 0.59f)
    triangle(0.18f to 1f, 0.18f to 0.41f, 0.6f to 0.41f)
}

/** The big battery: filled to [level], with a line every 10%. */
@Composable
internal fun BatteryColumn(
    height: Dp, level: Int, fill: Color, color: Color, background: Color,
    modifier: Modifier = Modifier,
    lineAt: (Int) -> Color = { color },
    lowFill: Int? = null,
    charging: Boolean = false,
    handles: @Composable BoxScope.() -> Unit = {},
) {
    Box(
        modifier.fillMaxWidth().height(height).drawBehind {
            drawRect(background)
            cap(color)
            fun part(percent: Int, paint: Color) {
                val h = size.height * percent / 100
                drawRect(paint, Offset(0f, size.height - h), Size(size.width, h))
            }
            part(level, fill)
            for (i in 1..9) drawRect(
                lineAt(100 - i * 10),
                Offset(size.width - 11.dp.toPx(), size.height * i / 10), Size(11.dp.toPx(), 2.dp.toPx()),
            )
            lowFill?.let { part(it, Orange) }
            if (charging) bolt()
        },
        content = handles,
    )
}

/**
 * Drags vertically, also while the handle itself moves. [drag] gets the distance in
 * pixels, downwards. A touch that hardly moves is a [tap].
 */
private fun Modifier.dragOrTap(start: () -> Unit, drag: (Float) -> Unit, end: (cancelled: Boolean) -> Unit, tap: () -> Unit): Modifier {
    var place: LayoutCoordinates? = null
    return onGloballyPositioned { place = it }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            fun y(at: Offset) = place?.takeIf { it.isAttached }?.localToRoot(at)?.y ?: at.y
            val from = y(down.position)
            var moved = false
            start()
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                if (change == null || change.isConsumed) {
                    end(true)
                    break
                }
                val distance = y(change.position) - from
                change.consume()
                if (abs(distance) >= 3.dp.toPx()) moved = true
                if (!change.pressed) {
                    end(!moved)
                    if (!moved) tap()
                    break
                }
                if (moved) drag(distance)
            }
        }
    }
}

/** The pill that sets an alarm level: drag it, or tap it for a list. */
@Composable
internal fun BoxScope.BatteryHandle(
    charge: Boolean, value: Int, height: Dp, line: Color,
    onChange: (Int) -> Unit, pick: () -> Unit, onDrag: (Int?) -> Unit = {},
) {
    var dragged by remember { mutableStateOf<Int?>(null) }
    val current by rememberUpdatedState(value)
    val changed by rememberUpdatedState(onChange)
    val picked by rememberUpdatedState(pick)
    val dragging by rememberUpdatedState(onDrag)
    val barHeight by rememberUpdatedState(height)
    val shown = dragged ?: value
    val range = if (charge) 60f..100f else 5f..50f
    DisposableEffect(Unit) { onDispose { dragging(null) } }

    val gesture = remember(charge) {
        // Read by the gesture, which outlives one composition.
        object {
            var density = 1f
            fun show(level: Int?) {
                dragged = level
                dragging(level)
            }
        }
    }
    gesture.density = androidx.compose.ui.platform.LocalDensity.current.density
    Box(
        Modifier.align(Alignment.TopCenter)
            .offset(y = height * (1 - shown / 100f) - 24.dp).fillMaxWidth().height(48.dp)
            .clearAndSetSemantics {
                contentDescription = if (charge) "Full charge alarm level" else "Low battery level"
                stateDescription = "$shown%"
                progressBarRangeInfo = ProgressBarRangeInfo(shown.toFloat(), range, if (charge) 7 else 44)
                setProgress { changed(snapLevel(it, charge)); true }
                onClick("Choose percentage") { picked(); true }
            }
            .then(remember(charge) {
                Modifier.dragOrTap(
                    start = { gesture.show(current) },
                    drag = { gesture.show(snapLevel(current - it * 100 / (barHeight.value * gesture.density), charge)) },
                    end = { cancelled ->
                        val level = dragged
                        gesture.show(null)
                        if (!cancelled && level != null && level != current) changed(level)
                    },
                    tap = { picked() },
                )
            }),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxWidth().height(3.dp).background(line))
        Row(
            Modifier.scale(if (dragged == null) 1f else 1.07f)
                .widthIn(max = 124.dp).fillMaxWidth(0.83f).height(46.dp)
                .background(if (charge) Yellow else Orange, CircleShape).border(3.dp, line, CircleShape),
            horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label("$shown%", 19f, Ink, font = Font.BOLD, maxScale = 1.15f, lines = 1)
            Box(Modifier.size(12.dp, 16.dp).drawBehind {
                fun arrow(y: Float, tip: Float) {
                    val w = 5.dp.toPx()
                    val x = size.width / 2
                    drawLine(Ink, Offset(x - w, y), Offset(x, y + tip), 2.dp.toPx())
                    drawLine(Ink, Offset(x, y + tip), Offset(x + w, y), 2.dp.toPx())
                }
                arrow(4.5.dp.toPx(), -5.dp.toPx())
                arrow(11.5.dp.toPx(), 5.dp.toPx())
            })
        }
    }
}

/** Quiet hours on a column that runs from noon to noon, with a handle at each end. */
@Composable
internal fun SleepColumn(
    start: Int, end: Int, height: Dp, modifier: Modifier = Modifier,
    change: (Int, Int) -> Unit, pick: (isStart: Boolean) -> Unit,
) {
    val spans = quietSpans(start, end)
    fun y(minutes: Int) = height * (minutes / 1440f)
    Box(modifier.fillMaxWidth().height(height).drawBehind {
        drawRect(Color(0xFF1C272D))
        cap(Paper)
        spans.forEach {
            drawRect(DeepBlue, Offset(0f, y(it.first).toPx()), Size(size.width, y(it.last - it.first).toPx()))
        }
        for (i in 0..12) drawRect(Paper, Offset(size.width - 14.dp.toPx(), y(i * 120).toPx()), Size(14.dp.toPx(), 1.dp.toPx()))
    }) {
        for (m in listOf(0, 720, 1440)) {
            Label(
                if (m == 720) "00:00" else "12:00", 14f, Paper,
                Modifier.offset(8.dp, y(m) + if (m == 1440) (-22).dp else 4.dp), font = Font.BOLD,
            )
        }
        spans.maxByOrNull { it.last - it.first }?.let {
            Label("☾", 36f, Blue, Modifier.align(Alignment.TopCenter).offset(y = y((it.first + it.last) / 2) - 21.dp).clearAndSetSemantics {}, maxScale = 1f)
        }
        SleepHandle(true, start, end, height, { change(it, end) }) { pick(true) }
        SleepHandle(false, end, start, height, { change(start, it) }) { pick(false) }
    }
}

@Composable
private fun BoxScope.SleepHandle(isStart: Boolean, value: Int, other: Int, height: Dp, onChange: (Int) -> Unit, pick: () -> Unit) {
    val current by rememberUpdatedState(value)
    val opposite by rememberUpdatedState(other)
    val changed by rememberUpdatedState(onChange)
    val picked by rememberUpdatedState(pick)
    val barHeight by rememberUpdatedState(height)
    val density by rememberUpdatedState(androidx.compose.ui.platform.LocalDensity.current.density)
    fun move(position: Int) = moveTime(position.coerceIn(0, 1425), opposite, current)?.let(changed)
    var origin by remember { mutableStateOf(0) }
    Box(
        Modifier.align(Alignment.TopCenter)
            .offset(y = height * (fromNoon(value) / 1440f) - 24.dp).fillMaxWidth().height(48.dp)
            .clearAndSetSemantics {
                contentDescription = if (isStart) "Quiet hours start" else "Quiet hours end"
                stateDescription = clock(value)
                progressBarRangeInfo = ProgressBarRangeInfo(fromNoon(value).toFloat(), 0f..1425f, 94)
                setProgress { move(it.roundToInt()); true }
                onClick("Choose time") { picked(); true }
            }
            .then(remember {
                Modifier.dragOrTap(
                    start = { origin = fromNoon(current) },
                    drag = { move(origin + (it * 1440 / (barHeight.value * density)).roundToInt()) },
                    end = {},
                    tap = { picked() },
                )
            }),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(Paper))
        Box(
            Modifier.background(Blue, CircleShape).border(2.dp, Paper, CircleShape).padding(horizontal = 11.dp, vertical = 8.dp),
        ) { Label("${clock(value)} ↕", 17f, Ink, font = Font.BOLD, maxScale = 1f, lines = 1) }
    }
}
