package com.anuj.notifguard.ui.components

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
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
import com.anuj.notifguard.ui.theme.WhiteCord
import com.anuj.notifguard.ui.theme.cord
import kotlin.math.abs

/** Where the phone's camera is. Every cord in the app comes out of it. [hole] false = none to draw a socket around. */
class Camera(val x: Dp, val y: Dp, val hole: Boolean)

val LocalCamera = staticCompositionLocalOf { Camera(192.dp, 17.dp, true) }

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

/** The ring around the camera. Drawn once, above every screen. */
@Composable
fun CameraSocket(modifier: Modifier = Modifier) {
    val camera = LocalCamera.current
    val rim = LocalBoard.current.line
    if (!camera.hole) return
    Canvas(modifier.size(camera.x + 20.dp, camera.y + 20.dp)) {
        val at = Offset(camera.x.toPx(), camera.y.toPx())
        drawCircle(rim, 18.dp.toPx(), at)
        drawCircle(Rubber, 16.6.dp.toPx(), at)
        drawCircle(Color.Black, 10.dp.toPx(), at)
    }
}

/** A person's plug end on, with their symbol or initial. Under 28 dp, leave the letter out. */
@Composable
fun Face(contact: Contact, size: Dp, modifier: Modifier = Modifier) =
    Face(contact.aura.cord, contact.symbol ?: contact.initial, size, modifier, contact.symbol != null, contact.kind == ContactKind.GROUP)

@Composable
fun Face(colors: CordColors, mark: String?, size: Dp, modifier: Modifier = Modifier, emoji: Boolean = false, group: Boolean = false) {
    val front = if (group) size * 0.8f else size
    Box(
        modifier.size(size).drawBehind {
            val r = this.size.minDimension / 2
            if (group) drawGroupFace(center, r, colors) else drawFace(center, r, colors)
        },
        Alignment.Center,
    ) {
        if (!mark.isNullOrEmpty()) Text(
            mark,
            Modifier.offset(x = (front - size) / 2),
            // Sized with the plug, not with the text setting: it has to stay inside.
            style = TextStyle(
                fontFamily = AnekNarrow,
                fontWeight = FontWeight.Bold,
                fontSize = with(LocalDensity.current) { (front * if (emoji) 0.5f else if (mark.length > 1) 0.5f else 0.56f).toSp() },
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

/** How far a plugged-in cord needs, from its socket's left edge to the right edge of the screen. */
val PlugSpace = 112.dp

/** Far enough out that the plug is past the edge of the screen. */
private const val ABSENT = -3.2f
private val PlugSocket = 21.dp

enum class PlugState {
    IN,
    /** Pulled out, resting beside the socket. */
    OUT,
    /** No plug at all, and the socket is small: most of a long list is like this. */
    NONE,
}

/**
 * A socket at the left of [PlugSpace] with a cord coming in from the right edge of the screen.
 * @param group three thinner cords, as a group's banner has
 * @param scale of the plug and socket; takes [PlugSpace] times this much width
 */
@Composable
fun PlugAndCord(colors: CordColors, state: PlugState, modifier: Modifier = Modifier, group: Boolean = false, scale: Float = 1f) {
    val rim = LocalBoard.current.line
    val seat by animateFloatAsState(
        when (state) { PlugState.IN -> 1f; PlugState.OUT -> 0f; PlugState.NONE -> ABSENT },
        if (LocalReducedMotion.current) tween(0) else spring(0.55f, 420f),
        label = "plug",
    )
    Spacer(
        modifier.width(PlugSpace * scale).heightIn(min = 48.dp * scale).drawWithCache {
            val path = Path()
            val dp = scale.dp.toPx()
            val stroke = CordStroke(TAIL_WIDTH * dp * if (group) 0.55f else 1f)
            onDrawBehind {
                val near = ((seat - ABSENT) / -ABSENT).coerceIn(0f, 1f)
                val at = Offset((PlugSocket.value + 1) * dp, size.height / 2)
                drawSocket(at, (11 + (PlugSocket.value - 11) * near) * dp, rim)
                if (near <= 0f) return@onDrawBehind
                val out = (1f - seat) * 30 * dp
                val drop = (1f - seat).coerceIn(0f, 1f) * 9 * dp
                val x = at.x + out
                val y = at.y + drop
                for (i in if (group) -1..1 else 0..0) {
                    path.rewind()
                    path.moveTo(x + (TAIL - 4) * dp, y + i * 2.5f * dp)
                    path.cubicTo(x + 64 * dp, y + i * 4 * dp, size.width - 12 * dp, y + (i * 11 - 5) * dp, size.width + 16 * dp, y + (i * 14 - 8) * dp)
                    drawCord(path, colors, stroke)
                }
                drawPlug(Offset(x, y), colors, dp, seated = seat > 0.6f)
            }
        },
    )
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

/** A checkbox: a socket, empty or with a white plug in it. */
@Composable
fun SocketCheck(on: Boolean, modifier: Modifier = Modifier, size: Dp = 32.dp) {
    Box(modifier, Alignment.Center) {
        SocketMark(size)
        if (on) Face(WhiteCord, null, size * 0.86f)
        if (on) GlyphIcon(Glyph.CHECK, tint = Rubber, size = size * 0.56f)
    }
}

class Choice<T>(val value: T, val title: String, val detail: String? = null, val enabled: Boolean = true)

/**
 * One plug, several sockets: every pick-one list in the app. Choosing pulls the plug out, runs it along
 * to the new socket and pushes it in.
 */
@Composable
fun <T> PlugChoice(options: List<Choice<T>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier, cord: CordColors = WhiteCord) {
    val rim = LocalBoard.current.line
    val board = LocalBoard.current
    val reduced = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val centres = remember { mutableStateMapOf<Int, Float>() }
    val index = options.indexOfFirst { it.value == selected }
    val target = centres[index]
    val y = remember { Animatable(Float.NaN) }
    val out = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(index) }
    LaunchedEffect(index, target) {
        if (target == null) return@LaunchedEffect
        // First layout, or the text size changed: nothing moved, so nothing should be seen moving.
        if (y.value.isNaN() || reduced || shown == index) {
            out.snapTo(0f)
            y.snapTo(target)
        } else {
            out.animateTo(1f, tween(90))
            y.animateTo(target, spring(0.85f, Spring.StiffnessMediumLow * 2))
            out.animateTo(0f, spring(0.6f, 900f))
        }
        shown = index
    }
    Column(
        modifier.fillMaxWidth().selectableGroup().drawWithCache {
            val path = Path()
            val dp = 1.dp.toPx()
            val stroke = CordStroke(TAIL_WIDTH * 0.8f * dp)
            onDrawBehind {
                val x = size.width - (PlugSpace - PlugSocket).toPx()
                centres.forEach { (i, cy) -> if (i < options.size) drawSocket(Offset(x, cy), (if (i == shown) 17 else 11) * dp, rim) }
                if (y.value.isNaN()) return@onDrawBehind
                val px = x + out.value * 24 * dp
                path.rewind()
                path.moveTo(px + (TAIL - 3) * 0.8f * dp, y.value)
                path.cubicTo(px + 56 * dp, y.value, size.width - 16 * dp, y.value + 4 * dp, size.width + 14 * dp, y.value + 7 * dp)
                drawCord(path, cord, stroke)
                drawPlug(Offset(px, y.value), cord, 0.8f * dp, seated = out.value < 0.4f)
            }
        },
    ) {
        options.forEachIndexed { i, option ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { centres[i] = it.positionInParent().y + it.size.height / 2f }
                    .selectable(option.value == selected, remember { MutableInteractionSource() }, null, option.enabled, Role.RadioButton) {
                        if (option.value != selected) haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        onSelect(option.value)
                    }
                    .heightIn(min = 56.dp)
                    .padding(start = Side, end = PlugSpace + 8.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    // What isn't chosen steps back, so the list reads as one answer.
                    val on = option.value == selected
                    Text(
                        option.title,
                        style = if (on) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                        color = if (on && option.enabled) board.ink else board.sub,
                    )
                    if (option.detail != null) Note(option.detail)
                }
            }
        }
    }
}
