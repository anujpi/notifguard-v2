package com.anuj.notifguard.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.SocketCheck
import com.anuj.notifguard.ui.components.TAIL
import com.anuj.notifguard.ui.components.TAIL_WIDTH
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.components.drawFace
import com.anuj.notifguard.ui.components.drawPlug
import com.anuj.notifguard.ui.components.drawSocket
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.Paint
import com.anuj.notifguard.ui.theme.PlateShape
import com.anuj.notifguard.ui.theme.Rubber
import com.anuj.notifguard.ui.theme.Steel
import com.anuj.notifguard.ui.theme.SteelDark
import com.anuj.notifguard.ui.theme.StrangerCord
import com.anuj.notifguard.ui.theme.moving
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private class Way(val mode: OthersMode, val title: String, val detail: String, val art: DrawScope.() -> Unit)

private val Ways = listOf(
    Way(OthersMode.SILENCE, "Leave in the shade", "Still there, without a sound") { shadeArt() },
    Way(OthersMode.TUCK_AWAY, "Move to the Quiet box", "Kept in this app instead") { quietBoxArt() },
)

/* Measures in dp, shared by the layout and the drawing. */
internal const val DiscRadius = 28f
private const val CordGap = 64f
/** Stacked, the first socket is lower in its plate, so the plates start nearer the disc. */
private const val StackGap = 28f
private const val PlateGap = 12f
private const val SocketRadius = 17f
/** dp per plug unit. */
private const val PlugUnit = 0.7f

/** Side by side: the socket's centre below the plate's top. */
private const val SocketDrop = 26f

/** Stacked: the plates stand this far in, leaving the cord a lane on their left. */
private const val Lane = 64f
private const val LaneX = 14f
private const val StackDiscX = 52f
private const val StackSocketX = 24f
private const val StackSocketY = 44f

/** In a low window: the people on the left, and the two places in words only on their right. */
private const val LowLane = 148f
private const val LowSocketY = 38f

private enum class Form { BESIDE, STACKED, LOW }

/** Where the sockets are, in pixels, as the layout last placed them. */
private class Sockets(val first: Offset, val second: Offset, val form: Form) {
    /** The plug goes in from the left instead of from above. */
    val stacked = form != Form.BESIDE

    /** Where everyone else stands. */
    fun disc(width: Float, height: Float, dp: Float) = when (form) {
        Form.BESIDE -> Offset(width / 2, DiscRadius * dp)
        Form.STACKED -> Offset(StackDiscX * dp, DiscRadius * dp)
        Form.LOW -> Offset(StackDiscX * dp, height / 2)
    }

    /** How far the cord lets the plug go: never so near the disc that it would have to double back. */
    fun reach(to: Offset, width: Float, height: Float, dp: Float): Offset {
        val tail = TAIL * PlugUnit * dp
        val disc = disc(width, height, dp)
        val left = when (form) {
            Form.BESIDE -> 12 * dp
            Form.STACKED -> LaneX * dp + tail + 8 * dp
            Form.LOW -> disc.x + DiscRadius * dp + tail * 0.6f
        }
        val top = if (form == Form.LOW) 8 * dp else disc.y + DiscRadius * dp + (if (stacked) 20 * dp else tail * 0.6f)
        return Offset(to.x.coerceIn(left, maxOf(left, width - 12 * dp)), to.y.coerceIn(top, maxOf(top, height - 12 * dp)))
    }

    /** Which place a plug let go at [at] falls into, 0 or 1, or null if it is over neither. */
    fun under(at: Offset, width: Float, dp: Float): Int? = when {
        (at - first).getDistance() < 44 * dp -> 0
        (at - second).getDistance() < 44 * dp -> 1
        form == Form.BESIDE -> if (at.y < first.y - SocketDrop * dp) null else if (at.x < width / 2) 0 else 1
        at.x < first.x - StackSocketX * dp || at.y < first.y - StackSocketY * dp -> null
        else -> if (at.y < second.y - (if (form == Form.LOW) LowSocketY else StackSocketY) * dp) 0 else 1
    }
}

/** The plug while a finger has it, and until it has come to rest. */
@Stable
private class Hand(val scope: CoroutineScope) {
    private val spot = Animatable(Offset.Zero, Offset.VectorConverter)
    private var settling: Job? = null
    private var into = -1
    var holds by mutableStateOf(false)
        private set
    val at get() = spot.value

    fun take(from: Offset) {
        settling?.cancel()
        settling = null
        move(from)
        holds = true
    }

    fun leave(chosen: Int) {
        if (settling == null || chosen == into) return
        settling?.cancel()
        settling = null
        holds = false
    }

    fun move(to: Offset) {
        scope.launch { spot.snapTo(to) }
    }

    fun letGo(into: Int, socket: Offset, still: Boolean) {
        this.into = into
        settling = scope.launch {
            if (still) spot.snapTo(socket) else spot.animateTo(socket, spring(0.5f, 380f, Offset(0.5f, 0.5f)))
            // The plate's own slide from one to the other has to be over, or the plug would be seen to jump back into it.
            if (!still) delay(120)
            holds = false
            settling = null
        }
    }
}

@Composable
private fun rememberHand(): Hand {
    val scope = rememberCoroutineScope()
    return remember { Hand(scope) }
}

/** The plug can be pulled out and pushed into the other socket. Let go over neither, it goes back into the one it came from. */
@Composable
private fun Modifier.pulled(hand: Hand, sockets: State<Sockets?>, selected: OthersMode, onPulled: () -> Unit, onSelect: (OthersMode) -> Unit): Modifier {
    val haptic = LocalHapticFeedback.current
    val still = LocalReducedMotion.current
    val now by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    val pulled by rememberUpdatedState(onPulled)
    return pointerInput(hand) {
        val dp = 1.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val s = sockets.value ?: return@awaitEachGesture
            val was = Ways.indexOfFirst { it.mode == now }
            val from = if (hand.holds) hand.at else if (was == 0) s.first else s.second
            // The middle of the plug, not of its tip.
            val body = from + if (s.stacked) Offset(-18 * dp, 0f) else Offset(0f, -18 * dp)
            if ((down.position - body).getDistance() > 32 * dp) return@awaitEachGesture
            var raw = from
            val first = awaitTouchSlopOrCancellation(down.id) { change, over ->
                change.consume()
                raw += over
            } ?: return@awaitEachGesture
            val width = size.width.toFloat()
            val height = size.height.toFloat()
            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
            hand.take(s.reach(raw, width, height, dp))
            val dropped = drag(first.id) {
                raw += it.positionChange()
                it.consume()
                hand.move(s.reach(raw, width, height, dp))
            }
            currentEvent.changes.forEach { it.consume() }
            val into = (if (dropped) s.under(s.reach(raw, width, height, dp), width, dp) else null) ?: was
            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
            hand.letGo(into, if (into == 0) s.first else s.second, still)
            if (into != was) select(Ways[into].mode)
            if (dropped) pulled()
        }
    }
}

/**
 * What happens to everyone else, shown as it is wired: one dark cord out of the people who weren't picked, plugged into
 * one of two places. Tapping the other plate moves the plug over, and so does pulling it out and pushing it in there.
 */
@Composable
fun Switchboard(selected: OthersMode, onSelect: (OthersMode) -> Unit, modifier: Modifier = Modifier, onPulled: () -> Unit = {}) {
    val sockets = remember { mutableStateOf<Sockets?>(null) }
    val at = animateFloatAsState(
        if (selected == Ways[0].mode) 0f else 1f,
        moving(tween(250, easing = FastOutSlowInEasing)),
        label = "plug",
    )
    val hand = rememberHand()
    // Chosen some other way while the plug still swings: it goes there, not back to where he let go.
    LaunchedEffect(selected) { hand.leave(Ways.indexOfFirst { it.mode == selected }) }
    val scale = LocalDensity.current.fontScale
    val haptic = LocalHapticFeedback.current
    // A phone on its side hasn't the height for the drawings, and the choice mustn't be below the fold.
    val low = LocalConfiguration.current.screenHeightDp < 480
    Layout(
        content = {
            Ways.forEach { way ->
                val on = way.mode == selected
                Plate(way, on, stacked = { sockets.value?.stacked == true }, large = low || scale > 1.15f, art = !low, ticked = { !hand.holds }) {
                    if (!on) haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onSelect(way.mode)
                }
            }
        },
        modifier = modifier.padding(horizontal = Side).fillMaxWidth().selectableGroup().testTag("switchboard").pulled(hand, sockets, selected, onPulled, onSelect).wiring(sockets, at, hand),
    ) { plates, constraints ->
        val width = constraints.maxWidth
        // Large text, or a narrow window, needs the whole width for its words.
        val stacked = scale > 1.15f || width < 300.dp.toPx()
        if (low) {
            val left = LowLane.dp.roundToPx()
            val gap = 8.dp.roundToPx()
            val placed = plates.map { it.measure(Constraints.fixedWidth((width - left).coerceAtLeast(0))) }
            val second = placed[0].height + gap
            val x = left + StackSocketX.dp.toPx()
            val y = LowSocketY.dp.toPx()
            sockets.value = Sockets(Offset(x, y), Offset(x, second + y), Form.LOW)
            return@Layout layout(width, second + placed[1].height) {
                placed[0].place(left, 0)
                placed[1].place(left, second)
            }
        }
        val top = (DiscRadius * 2 + if (stacked) StackGap else CordGap).dp.roundToPx()
        val gap = PlateGap.dp.roundToPx()
        if (stacked) {
            val left = Lane.dp.roundToPx()
            val placed = plates.map { it.measure(Constraints.fixedWidth(width - left)) }
            val second = top + placed[0].height + gap
            val x = left + StackSocketX.dp.toPx()
            val y = StackSocketY.dp.toPx()
            sockets.value = Sockets(Offset(x, top + y), Offset(x, second + y), Form.STACKED)
            layout(width, second + placed[1].height) {
                placed[0].place(left, top)
                placed[1].place(left, second)
            }
        } else {
            val each = (width - gap) / 2
            val height = plates.maxOf { it.maxIntrinsicHeight(each) }
            val placed = plates.map { it.measure(Constraints.fixed(each, height)) }
            val y = top + SocketDrop.dp.toPx()
            sockets.value = Sockets(Offset(each / 2f, y), Offset(width - each / 2f, y), Form.BESIDE)
            layout(width, top + height) {
                placed[0].place(0, top)
                placed[1].place(width - each, top)
            }
        }
    }
}

/** One square-cut plate: room for a socket, a small drawing, and the choice in words. The whole of it is the target. */
@Composable
private fun Plate(way: Way, on: Boolean, stacked: () -> Boolean, large: Boolean, art: Boolean, ticked: () -> Boolean, onClick: () -> Unit) {
    val board = LocalBoard.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // Known before the layout runs for large text; a narrow window at ordinary text size stacks too.
    val wide = large || stacked()
    Box(
        Modifier
            .background(if (pressed) Rubber else board.low, PlateShape)
            .selectable(on, source, null, role = Role.RadioButton, onClick = onClick),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(
                start = if (wide) (StackSocketX + SocketRadius + 12).dp else 8.dp,
                end = if (wide) 12.dp else 8.dp,
                top = if (wide) 12.dp else (SocketDrop + SocketRadius + 12).dp,
                bottom = if (art) 16.dp else 12.dp,
            ),
            horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            if (art) Canvas(Modifier.size(80.dp, 80.dp)) { way.art(this) }
            val align = if (wide) TextAlign.Start else TextAlign.Center
            val title = MaterialTheme.typography.titleMedium
            Text(
                way.title,
                // Narrow enough that both break in two, so the plates read as a pair.
                Modifier.padding(top = if (art) 12.dp else 0.dp).then(if (wide) Modifier else Modifier.widthIn(max = 132.dp)),
                style = title.copy(fontWeight = if (on) FontWeight.Bold else FontWeight(450), lineBreak = LineBreak.Heading, textAlign = align),
                color = board.ink,
                minLines = if (wide) 1 else 2,
            )
            Text(
                way.detail,
                // Two here as well, counted as two: one that only just fits is measured as one and then broken, and the second is lost.
                Modifier.padding(top = 4.dp).then(if (wide) Modifier else Modifier.widthIn(max = 132.dp)),
                style = MaterialTheme.typography.bodySmall.copy(lineBreak = LineBreak.Heading, textAlign = align),
                color = board.sub,
                minLines = if (wide) 1 else 2,
            )
        }
        // Out of its socket it isn't chosen yet, and the plug would pass over the tick.
        if (on && ticked()) SocketCheck(true, Modifier.align(Alignment.TopEnd).padding(8.dp), size = 26.dp)
    }
}

/** The disc, the two sockets, and the one cord with its plug, over the plates. */
@Composable
private fun Modifier.wiring(sockets: State<Sockets?>, at: State<Float>, hand: Hand): Modifier {
    val board = LocalBoard.current
    return drawWithCache {
        val dp = 1.dp.toPx()
        val unit = PlugUnit * dp
        val stroke = CordStroke(TAIL_WIDTH * unit)
        val cord = Path()
        val r = DiscRadius * dp
        val crowd = Crowd(dp)
        onDrawWithContent {
            drawContent()
            val s = sockets.value ?: return@onDrawWithContent
            val rim = board.line
            drawSocket(s.first, SocketRadius * dp, rim)
            drawSocket(s.second, SocketRadius * dp, rim)
            val t = at.value
            val lift = sin(PI * t).toFloat().coerceAtLeast(0f)
            val sx = s.first.x + (s.second.x - s.first.x) * t
            val sy = s.first.y + (s.second.y - s.first.y) * t
            // Out of its socket, over, and into the other.
            val seat = when {
                hand.holds -> hand.at
                s.stacked -> Offset(sx - lift * 14 * dp, sy)
                else -> Offset(sx, sy - lift * 20 * dp)
            }
            val seated = minOf((seat - s.first).getDistance(), (seat - s.second).getDistance()) < 2 * dp
            val degrees = if (s.stacked) 180f else -90f
            val disc = s.disc(size.width, size.height, dp)
            cord.rewind()
            cord.moveTo(disc.x, disc.y)
            // 3 units into the tail; the plug's collar covers the join.
            val tail = (TAIL - 3) * unit
            if (s.form == Form.LOW) {
                val end = seat.x - tail
                val run = end - disc.x
                cord.cubicTo(disc.x + run * 0.75f, disc.y, end - run * 0.5f, seat.y, end, seat.y)
            } else if (s.stacked) {
                val end = seat.x - tail
                val lane = LaneX * dp
                val bend = 36 * dp
                cord.cubicTo(disc.x, disc.y + 44 * dp, lane, disc.y + 28 * dp, lane, disc.y + 56 * dp)
                cord.lineTo(lane, seat.y - bend)
                cord.cubicTo(lane, seat.y - bend * 0.35f, lane + (end - lane) * 0.4f, seat.y, end, seat.y)
            } else {
                val end = seat.y - tail
                val drop = end - disc.y
                // The closer under the disc, the straighter: full handles there would fold it into an S.
                val aside = (abs(seat.x - disc.x) / (70 * dp)).coerceAtMost(1f)
                cord.cubicTo(disc.x, disc.y + drop * (0.4f + 0.55f * aside), seat.x, end - drop * (0.3f + 0.45f * aside), seat.x, end)
            }
            crowd.behind(this, disc, rim, board.ground)
            drawPlug(seat, StrangerCord, unit, degrees, seated, halo = rim)
            drawCord(cord, StrangerCord, stroke, halo = rim)
            drawPlug(seat, StrangerCord, unit, degrees, seated)
            crowd.front(this, disc, rim)
        }
    }
}

/** Everyone who wasn't picked: one dark disc with more of them behind it, none with a face of their own. */
internal class Crowd(private val dp: Float) {
    private val head = Path()

    /** The others, and the gap that keeps the front one clear of them. The cord goes over this. */
    fun behind(scope: DrawScope, at: Offset, rim: Color, ground: Color) = with(scope) {
        val r = DiscRadius * dp
        for (side in -1..1 step 2) one(Offset(at.x + side * r * 1.05f, at.y + r * 0.1f), r * 0.7f, rim)
        drawCircle(ground, r + 3 * dp, at)
    }

    fun front(scope: DrawScope, at: Offset, rim: Color) = with(scope) { one(at, DiscRadius * dp, rim) }

    private fun DrawScope.one(at: Offset, r: Float, rim: Color) {
        drawCircle(rim, r, at)
        drawFace(at, r - 1.5f * dp, StrangerCord)
        head.rewind()
        head.addOval(Rect(at, r - 1.5f * dp))
        clipPath(head) {
            drawCircle(SteelDark, r * 0.29f, Offset(at.x, at.y - r * 0.2f))
            drawOval(SteelDark, Offset(at.x - r * 0.58f, at.y + r * 0.2f), Size(r * 1.16f, r * 1.1f))
        }
    }
}

/** Steel in shadow. */
internal val Quiet = Color(0xFF6D7573)

/** A phone with its shade pulled down: two rows sitting there, no colour, no sound. Drawn on an 80 by 80 field. */
private fun DrawScope.shadeArt() {
    val u = size.width / 80f
    fun round(color: Color, x: Float, y: Float, w: Float, h: Float, corner: Float) =
        drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(corner * u))
    val rim = Color(0xFF86B5A4)
    round(rim, 13f, 0f, 54f, 80f, 11f)
    round(Rubber, 14.5f, 1.5f, 51f, 77f, 9.5f)
    round(Color.Black, 17f, 4f, 46f, 72f, 7f)
    // The shade, with its shadow on the screen below.
    round(Color(0xFF232829), 17f, 4f, 46f, 55f, 7f)
    round(Color(0xFF3A4145), 17f, 4f, 46f, 52f, 7f)
    round(Rubber, 36f, 7f, 8f, 3f, 1.5f)
    for (y in listOf(16f, 32f)) {
        round(Color(0xFF596064), 20f, y + 1.5f, 40f, 12f, 3f)
        round(Steel, 20f, y, 40f, 12f, 3f)
        drawCircle(Quiet, 3f * u, Offset(26f * u, (y + 6f) * u))
        round(Quiet, 32f, y + 2.5f, 21f, 2.5f, 1.2f)
        round(SteelDark, 32f, y + 7f, 15f, 2.5f, 1.2f)
    }
    round(Steel, 33f, 50f, 14f, 3f, 1.5f)
}

/** A steel box with messages put away in it, or open and [empty]. */
internal fun DrawScope.quietBoxArt(empty: Boolean = false) {
    val u = size.width / 80f
    fun rect(color: Color, x: Float, y: Float, w: Float, h: Float, corner: Float = 0f) =
        drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(corner * u))
    // The inside, seen over the front edge.
    rect(SteelDark, 8f, 30f, 64f, 20f, 5f)
    rect(Rubber, 12f, 34f, 56f, 14f, 2f)
    if (empty) {
        // Open, its lid up behind it, with the light falling on the floor.
        rect(Quiet, 10f, 6f, 60f, 27f, 5f)
        rect(Steel, 10f, 6f, 60f, 24f, 5f)
        rect(SteelDark, 15f, 11f, 50f, 15f, 2f)
        rect(Quiet, 20f, 28f, 8f, 5f, 1f)
        rect(Quiet, 52f, 28f, 8f, 5f, 1f)
        rect(Color(0xFF2B3133), 16f, 39f, 48f, 9f, 1f)
    } else twoMessages(u)
    boxFront(8f * u, 45f * u, 64f * u, 35f * u, u)
}

/**
 * The front of the box, with a lit lip, a card holder and the shadow under it. [u] is one unit of the drawing, which is 35
 * tall; the Quiet box page stretches it as wide as its cards.
 */
internal fun DrawScope.boxFront(left: Float, top: Float, width: Float, height: Float, u: Float) {
    fun rect(color: Color, x: Float, y: Float, w: Float, h: Float, corner: Float) =
        drawRoundRect(color, Offset(left + x, top + y), Size(w, h), CornerRadius(corner * u))
    val middle = width / 2
    rect(Quiet, 0f, 0f, width, height, 5f)
    rect(Steel, 0f, 0f, width, height - 4 * u, 5f)
    rect(Paint, 0f, 0f, width, 3 * u, 1.5f)
    rect(Rubber, middle - 12 * u, 10 * u, 24 * u, 10 * u, 3f)
    rect(Steel, middle - 9 * u, 16 * u, 18 * u, 4 * u, 1f)
    rect(SteelDark, 6 * u, 24 * u, 3 * u, 3 * u, 1.5f)
    rect(SteelDark, width - 9 * u, 24 * u, 3 * u, 3 * u, 1.5f)
}

/** Standing in the box, the back one leaning. */
private fun DrawScope.twoMessages(u: Float) {
    fun rect(color: Color, x: Float, y: Float, w: Float, h: Float, corner: Float = 0f) =
        drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(corner * u))
    rotate(-9f, Offset(30f * u, 44f * u)) {
        rect(SteelDark, 17f, 14f, 30f, 36f, 3f)
        rect(Steel, 17f, 12.5f, 30f, 36f, 3f)
        rect(SteelDark, 22f, 19f, 18f, 3f, 1.5f)
    }
    rotate(6f, Offset(48f * u, 44f * u)) {
        rect(SteelDark, 32f, 22f, 32f, 30f, 3f)
        rect(Paint, 32f, 20f, 32f, 30f, 3f)
        rect(Quiet, 37f, 26f, 22f, 3f, 1.5f)
        rect(SteelDark, 37f, 33f, 15f, 3f, 1.5f)
    }
}
