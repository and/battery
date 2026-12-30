package com.anddev.batteryalert.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.graphics.Typeface
import android.text.format.DateFormat
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.anddev.batteryalert.MainApplication

internal val Ink = Color(0xFF14181A)
internal val Orange = Color(0xFFFF6943)
internal val Yellow = Color(0xFFFFD33E)
internal val Night = Color(0xFF0D1317)
internal val Paper = Color(0xFFE6EBEC)
internal val Blue = Color(0xFF90C2EA)
internal val DeepBlue = Color(0xFF204968)

/**
 * Colours for the light and dark theme. The red and green also differ in brightness,
 * and a state is always written out and shown by position, so colour is never the only cue.
 */
internal class Palette(val dark: Boolean) {
    val background = if (dark) Night else Paper
    val text = if (dark) Color(0xFFEAF2F6) else Ink
    val rule = if (dark) Color(0xFF405360) else Color(0xFF9CAEB7)
    val control = if (dark) Color(0xFF657F91) else Color(0xFF687C88)
    val column = if (dark) Color(0xFF1C272D) else Color(0xFFCCD3D5)
    val red = if (dark) Color(0xFFFF5A4D) else Color(0xFFC4281A)
    val green = if (dark) Color(0xFF7BE39A) else Color(0xFF0B6B34)
}

@Composable
internal fun palette(): Palette {
    val dark = isSystemInDarkTheme()
    return remember(dark) { Palette(dark) }
}

internal enum class Font(val weight: Int, val width: Float) {
    REGULAR(600, 100f), BOLD(700, 100f), NARROW(900, 62.5f);

    private var family: FontFamily? = null
    fun family(app: MainApplication): FontFamily =
        family ?: FontFamily(app.archivo(weight, width) as Typeface).also { family = it }
}

/**
 * Text in the app's font. [size] is in dp and grows with the phone's font size up to
 * [maxScale] times. With [minFit], the text stays on [lines] lines by shrinking to that share.
 */
@Composable
internal fun Label(
    text: String,
    size: Float,
    color: Color,
    modifier: Modifier = Modifier,
    font: Font = Font.REGULAR,
    maxScale: Float = 1.2f,
    lines: Int = Int.MAX_VALUE,
    minFit: Float? = null,
    align: TextAlign = TextAlign.Start,
    lineHeight: Float? = null,
    underline: Boolean = false,
) {
    val density = LocalDensity.current
    // Android enlarges big text less than small text, so ask it for the size of each.
    fun sized(value: Float) = with(density) { minOf(value.sp.toDp(), (value * maxScale).dp).toSp() }
    val app = LocalContext.current.applicationContext as MainApplication
    @Suppress("DEPRECATION")
    BasicText(
        text, modifier,
        style = TextStyle(
            color = color,
            fontSize = sized(size),
            fontFamily = font.family(app),
            textAlign = align,
            lineHeight = lineHeight?.let(::sized) ?: TextUnit.Unspecified,
            textDecoration = if (underline) TextDecoration.Underline else null,
            platformStyle = PlatformTextStyle(includeFontPadding = font != Font.NARROW),
        ),
        maxLines = lines,
        autoSize = minFit?.let { TextAutoSize.StepBased(sized(size * it), sized(size), sized(0.5f)) },
    )
}

/** Clickable without a ripple: the control fades a little while pressed. */
internal fun Modifier.tap(
    label: String? = null, role: Role = Role.Button, enabled: Boolean = true, onClick: () -> Unit,
) = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    alpha(if (pressed) 0.72f else 1f)
        .clickable(source, null, enabled = enabled, role = role, onClick = onClick)
        .then(if (label == null) Modifier else Modifier.semantics { contentDescription = label })
}

/** An outlined, rounded button. */
@Composable
internal fun Pill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    enabled: Boolean = true,
    height: Dp = 40.dp,
    size: Float = 14f,
    color: Color = palette().text,
    border: Color? = palette().control,
    borderWidth: Dp = 1.25.dp,
    padding: Dp = 13.dp,
) {
    Box(
        modifier.tap(label, enabled = enabled, onClick = onClick).height(height)
            .then(if (border == null) Modifier else Modifier.border(borderWidth, border, CircleShape))
            .padding(horizontal = padding),
        contentAlignment = Alignment.Center,
    ) { Label(text, size, color, font = Font.BOLD, maxScale = 1.15f, lines = 1) }
}

/** The filled main button. */
@Composable
internal fun MainButton(
    text: String, background: Color, color: Color, onClick: () -> Unit,
    modifier: Modifier = Modifier, height: Dp = 72.dp, size: Float = 20f,
) {
    Box(
        modifier.tap(onClick = onClick).height(height).background(background, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Label(text, size, color, font = Font.BOLD, maxScale = 1.15f) }
}

/** [alarm] switches are green when on and red when off. Others are blue. */
@Composable
internal fun Toggle(on: Boolean, label: String, alarm: Boolean = false, onChange: (Boolean) -> Unit) {
    val c = palette()
    val border = when {
        alarm -> if (on) c.green else c.red
        c.dark -> if (on) Color(0xFF659FC7) else Color(0xFF8DA4B3)
        else -> Color(0xFF131A20)
    }
    val track = when {
        on && alarm -> c.green
        on -> if (c.dark) Color(0xFF83CBFF) else Color(0xFF075EA7)
        else -> if (c.dark) Color(0xFF34424C) else Color(0xFFC5D0D7)
    }
    val thumb = when {
        on -> if (c.dark) Ink else Color.White
        alarm -> c.red
        else -> c.text
    }
    Box(
        Modifier.toggleable(on, remember { MutableInteractionSource() }, null, role = Role.Switch, onValueChange = onChange)
            .semantics { contentDescription = label }
            .padding(vertical = 4.5.dp).size(54.dp, 31.dp)
            .background(track, RoundedCornerShape(16.dp)).border(2.dp, border, RoundedCornerShape(16.dp))
            .padding(horizontal = 5.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(21.dp).background(thumb, CircleShape)) }
}

/** Screen edges covered by system bars or a camera cutout. */
@Composable
internal fun screenInsets(): PaddingValues {
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val density = LocalDensity.current
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    return with(density) {
        PaddingValues.Absolute(
            insets.getLeft(density, direction).toDp(), insets.getTop(density).toDp(),
            insets.getRight(density, direction).toDp(), insets.getBottom(density).toDp(),
        )
    }
}

/** Dark or light system icons, to stand out on this page's background. */
@Composable
internal fun SystemIcons(dark: Boolean) {
    val window = LocalActivity.current?.window ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}

internal fun pickLevel(activity: Activity, charge: Boolean, current: Int, picked: (Int) -> Unit) {
    val levels = if (charge) (60..100 step 5).toList() else (5..50).toList()
    AlertDialog.Builder(activity)
        .setTitle(if (charge) "Full charge alarm" else "Low battery")
        .setSingleChoiceItems(levels.map { "$it%" }.toTypedArray(), levels.indexOf(current)) { dialog, index ->
            picked(levels[index])
            dialog.dismiss()
        }
        .setNegativeButton("Cancel", null)
        .show()
}

internal fun pickTime(activity: Activity, minutes: Int, picked: (Int) -> Unit) {
    TimePickerDialog(
        activity, { _, hour, minute -> picked(hour * 60 + minute) },
        minutes / 60, minutes % 60, DateFormat.is24HourFormat(activity),
    ).show()
}
