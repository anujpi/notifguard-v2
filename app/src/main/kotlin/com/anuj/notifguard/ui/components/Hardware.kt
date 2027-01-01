package com.anuj.notifguard.ui.components

import androidx.compose.ui.semantics.clearAndSetSemantics
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.ui.initial
import com.anuj.notifguard.ui.theme.AnekNarrow
import com.anuj.notifguard.ui.theme.CordColors
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.Paint
import com.anuj.notifguard.ui.theme.Rubber
import com.anuj.notifguard.ui.theme.SteelDark
import com.anuj.notifguard.ui.theme.cord
import kotlin.math.abs

/** Where the phone's camera is. Every cord in the app comes out of it. [hole] false = none to draw a socket around. */
class Camera(val x: Dp, val y: Dp, val hole: Boolean)

val LocalCamera = staticCompositionLocalOf { Camera(192.dp, 17.dp, true) }

/** What the page on show says about its cord: how many pixels it has scrolled away from the camera. */
internal class Cords {
    val pages = mutableStateListOf<() -> Float>()
}

internal val LocalCords = staticCompositionLocalOf { Cords() }

/** The camera's ring goes as this page's cord scrolls away from it; a page with no cord at all gives something huge. */
@Composable
fun RingFollows(scrolled: () -> Float) {
    val cords = LocalCords.current
    val latest by rememberUpdatedState(scrolled)
    DisposableEffect(cords) {
        val page = { latest() }
        cords.pages += page
        onDispose { cords.pages -= page }
    }
}

@Composable
fun rememberCamera(): Camera {
    val view = LocalView.current
    val density = LocalDensity.current
    val width = LocalConfiguration.current.screenWidthDp.dp
    // Read so a new cut-out or bar height is picked up.
    val cutout = WindowInsets.displayCutout.getTop(density)
    val bar = WindowInsets.statusBars.getTop(density)
    return remember(view, density, width, cutout, bar) { view.camera(density.density, width, bar) }
}

private fun View.camera(density: Float, width: Dp, bar: Int): Camera {
    val hole = rootWindowInsets?.displayCutout?.boundingRectTop?.takeIf { !it.isEmpty && abs(it.exactCenterX() / density - width.value / 2) < width.value * 0.12f }
        ?: return Camera(width / 2, 0.dp, false)
    // Punch-hole rects usually start at the screen edge, so the lens sits at the bottom of them.
    val y = maxOf(hole.bottom - hole.width() / 2f, hole.exactCenterY()).coerceAtMost(maxOf(bar, hole.bottom).toFloat())
    return Camera((hole.exactCenterX() / density).dp, (y / density).dp, true)
}

/** The ring around the camera, above every screen. Only where a cord leaves it: [shown] 0..1. */
@Composable
fun CameraSocket(modifier: Modifier = Modifier, shown: () -> Float = { 1f }) {
    val camera = LocalCamera.current
    val cords = LocalCords.current
    val rim = LocalBoard.current.line
    if (!camera.hole) return
    Canvas(modifier.size(camera.x + 20.dp, camera.y + 20.dp)) {
        val away = cords.pages.lastOrNull()?.invoke() ?: 0f
        val alpha = shown() * (1 - away / 40.dp.toPx()).coerceIn(0f, 1f)
        if (alpha == 0f) return@Canvas
        val at = Offset(camera.x.toPx(), camera.y.toPx())
        drawCircle(rim, 18.dp.toPx(), at, alpha)
        drawCircle(Rubber, 16.6.dp.toPx(), at, alpha)
        drawCircle(Color.Black, 10.dp.toPx(), at, alpha)
    }
}

/** A person's plug end on, with their symbol or initial. Under 28 dp, leave the letter out. */
@Composable
fun Face(contact: Contact, size: Dp, modifier: Modifier = Modifier) =
    Face(contact.aura.cord, contact.symbol ?: contact.initial, size, modifier, contact.kind == ContactKind.GROUP)

@Composable
fun Face(colors: CordColors, mark: String?, size: Dp, modifier: Modifier = Modifier, group: Boolean = false) {
    val front = if (group) size * GROUP_FRONT else size
    val symbol = remember(mark) { symbolPath(mark) }
    Box(
        modifier.size(size).drawBehind {
            val r = this.size.minDimension / 2
            if (group) drawGroupFace(center, r, colors) else drawFace(center, r, colors)
            if (symbol != null) drawSymbol(symbol, Offset(center.x + (front.toPx() / 2 - r), center.y - r * 0.03f), front.toPx() * 0.6f, Rubber)
        },
        Alignment.Center,
    ) {
        if (!mark.isNullOrEmpty() && symbol == null) Text(
            mark,
            // Never read out: the name stands beside every face, and a lone letter means nothing.
            Modifier.offset(x = (front - size) / 2).clearAndSetSemantics {},
            // Sized with the plug, not with the text setting: it has to stay inside.
            style = TextStyle(
                fontFamily = AnekNarrow,
                fontWeight = FontWeight.Bold,
                fontSize = with(LocalDensity.current) { (front * if (mark.length > 1) 0.5f else 0.56f).toSp() },
                lineHeight = with(LocalDensity.current) { (front * 0.7f).toSp() },
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            color = Rubber,
            maxLines = 1,
        )
    }
}

/** An empty or covered socket, for lists and empty screens. */
@Composable
fun SocketMark(size: Dp, modifier: Modifier = Modifier, covered: Boolean = false, open: Float = 0f) {
    val rim = LocalBoard.current.line
    Canvas(modifier.size(size)) {
        if (covered) drawShutter(center, this.size.minDimension / 2, rim, open) else drawSocket(center, this.size.minDimension / 2, rim)
    }
}

/** The guard switch. Says what it is and how it stands; nothing else has to explain it. */
@Composable
fun GuardLever(on: Boolean, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val board = LocalBoard.current
    val haptic = LocalHapticFeedback.current
    val cap by animateFloatAsState(if (on) 1f else 0f, if (LocalReducedMotion.current) tween(0) else spring(0.7f, 700f), label = "lever")
    Row(
        modifier
            .toggleable(on, remember { MutableInteractionSource() }, null, role = Role.Switch) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onToggle(it)
            }
            .semantics(mergeDescendants = true) {
                contentDescription = "Guard"
                stateDescription = if (on) "On" else "Off"
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(96.dp, 54.dp)) { drawLever(cap, board.line, Paint, SteelDark) }
        Spacer(Modifier.width(14.dp))
        Text(if (on) "Guard on" else "Guard off", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = board.ink, maxLines = 1, softWrap = false)
    }
}

/** The same switch, small, for settings. Off also loses its white cap. */
@Composable
fun SmallLever(on: Boolean, modifier: Modifier = Modifier) {
    val line = LocalBoard.current.line
    val cap by animateFloatAsState(if (on) 1f else 0f, if (LocalReducedMotion.current) tween(0) else spring(0.7f, 700f), label = "lever")
    Canvas(modifier.size(56.dp, 32.dp)) { drawLever(cap, line, if (on) Paint else SteelDark, if (on) SteelDark else Rubber) }
}

/** A choice: an open ring, or filled with a tick. Nothing connects here, so it isn't a socket. */
@Composable
fun SocketCheck(on: Boolean, modifier: Modifier = Modifier, size: Dp = 32.dp) {
    Box(modifier, Alignment.Center) {
        val board = LocalBoard.current
        Canvas(Modifier.size(size)) {
            val line = 2.dp.toPx()
            if (on) drawCircle(board.ink) else drawCircle(board.line, (this.size.minDimension - line) / 2, style = Stroke(line))
        }
        if (on) GlyphIcon(Glyph.CHECK, tint = board.onInk, size = size * 0.6f)
    }
}

class Choice<T>(val value: T, val title: String, val detail: String? = null, val enabled: Boolean = true)

/** Pick one: the answer is bold with a tick, the rest step back. */
@Composable
fun <T> PickOne(options: List<Choice<T>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val board = LocalBoard.current
    val haptic = LocalHapticFeedback.current
    Column(modifier.fillMaxWidth().selectableGroup()) {
        options.forEach { option ->
            val on = option.value == selected
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(on, remember { MutableInteractionSource() }, null, option.enabled, Role.RadioButton) {
                        if (!on) haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onSelect(option.value)
                    }
                    .heightIn(min = 56.dp)
                    .padding(horizontal = Side, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RowText(option.title, option.detail, Modifier.weight(1f).padding(end = 16.dp), strong = on, color = if (option.enabled) board.ink else board.sub)
                SocketCheck(on, size = 28.dp)
            }
        }
    }
}
