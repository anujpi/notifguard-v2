package com.anuj.notifguard.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.ui.theme.CordColors
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.WhiteCord
import com.anuj.notifguard.ui.theme.cord
import com.anuj.notifguard.ui.theme.lerpCord

/** Colours of the crowd that pours in when the guard is off. */
private val crowd = listOf(Aura.ICE, Aura.JADE, Aura.OCEAN, Aura.EMBER, Aura.ICE, Aura.ORCHID, Aura.OCEAN, Aura.ICE, Aura.ROSE, Aura.EMBER, Aura.ICE).map { it.cord }

/**
 * Cords leaving the camera and running off the right edge between [from] and [to] (measured from the
 * top of the screen). First in the list is the uppermost. They never enter the area left of the camera
 * or below [to], so text can be set there.
 *
 * @param crowded 0..1: how much of everyone else's cords has come out of the camera too
 * @param sway moves the cords sideways by this many dp, for a nudge after something changed
 */
fun Modifier.cordFan(
    cords: List<CordColors>,
    camera: Camera,
    from: Dp,
    to: Dp,
    crowded: () -> Float = { 0f },
    sway: () -> Float = { 0f },
): Modifier = drawWithCache {
    val dp = 1.dp.toPx()
    val path = Path()
    val part = Path()
    val measure = PathMeasure()
    val n = cords.size
    val width = (if (n <= 4) 13f else 13f - (n - 4) * 1.6f).coerceAtLeast(7f)
    val own = CordStroke(width * dp)
    val many = CordStroke(10 * dp)
    val cx = camera.x.toPx()
    val cy = camera.y.toPx()
    val top = from.toPx()
    val run = to.toPx() - top
    fun route(t: Float, s: Float) {
        val end = top + run * t
        val fall = end - cy
        val right = size.width + 18 * dp
        path.rewind()
        path.moveTo(cx, cy)
        path.cubicTo(
            cx + (4 - 4 * t) * dp + s, cy + fall * (0.62f + 0.2f * t),
            right - (right - cx) * (0.52f - 0.12f * t) + s, end - fall * (0.62f - 0.1f * t),
            right, end,
        )
    }
    onDrawBehind {
        val s = sway() * dp
        val out = crowded()
        if (out > 0.001f) for (i in crowd.indices.reversed()) {
            route((i + 0.5f) / crowd.size, s)
            // Each one starts a little after the one above it.
            val grown = ((out * 1.6f - 0.6f * i / crowd.size)).coerceIn(0f, 1f)
            if (grown <= 0f) continue
            measure.setPath(path, false)
            part.rewind()
            measure.getSegment(0f, measure.length * grown, part, true)
            drawCord(part, crowd[i], many)
        }
        for (i in n - 1 downTo 0) {
            route(if (n == 1) 0.3f else i / (n - 1f), s)
            drawCord(path, cords[i], own)
        }
    }
}

/**
 * Cords running down the left of a page, one per person, with messages as stops on them.
 * Up to three keep full width; more are drawn closer and thinner so the text edge never moves.
 */
class Lanes(val cords: List<CordColors>, private val ids: List<Long>) {
    private val n = cords.size.coerceAtLeast(1)
    val pitch: Dp = if (n <= 3) 22.dp else (50f / (n - 1)).dp
    val width: Dp = if (n <= 3) 11.dp else (pitch * 0.56f).coerceIn(4.dp, 11.dp)
    fun x(i: Int): Dp = 30.dp + pitch * i
    /** -1 for someone who was deleted since. */
    fun of(contactId: Long?): Int = ids.indexOf(contactId)

    companion object {
        /** Where text starts beside lanes. */
        val Gutter = 104.dp
        val Single = 72.dp
    }
}

@Composable
fun rememberLanes(people: List<Contact>): Lanes = remember(people.map { it.id to it.aura }) { Lanes(people.map { it.aura.cord }, people.map { it.id }) }

/** One lane, for a page about a single cord. */
fun singleLane(cord: CordColors) = Lanes(listOf(cord), listOf(0L))

/**
 * The lanes of a whole page: from the camera across to the left, then down to the bottom edge. Put it on
 * the page's box, behind the list, so the cords never end where the messages do.
 *
 * @param scrolled pixels the page has moved up; the bend goes with it. Anything huge once it is off screen.
 * @param only the lane that stays bright when the page is filtered
 */
fun Modifier.lanePage(lanes: Lanes, camera: Camera, ground: Color, only: Int? = null, scrolled: () -> Float = { 0f }): Modifier = drawWithCache {
    val dp = 1.dp.toPx()
    val w = lanes.width.toPx()
    val stroke = CordStroke(w, StrokeCap.Butt)
    val cx = camera.x.toPx()
    val cy = camera.y.toPx()
    val n = lanes.cords.size
    val turns = FloatArray(n)
    val paths = List(n) { i ->
        val x = lanes.x(i).toPx()
        // The leftmost lane takes the highest road, so no two cross.
        val road = cy + (22 + 15f * i * (lanes.pitch / 22.dp)) * dp
        turns[i] = road + 92 * dp
        Path().apply {
            moveTo(cx, cy)
            cubicTo(cx - 6 * dp, road, x, road - 8 * dp, x, turns[i])
        }
    }
    val shown = lanes.cords.mapIndexed { i, c -> dimmed(c, only, i, ground) }
    onDrawBehind {
        val up = scrolled()
        for (i in n - 1 downTo 0) {
            if (turns[i] > up) translate(0f, -up) { drawCord(paths[i], shown[i], stroke, lift = 0f) }
            // Over the end of the bend, whose layers are not cut off level.
            drawLane(lanes.x(i).toPx(), (turns[i] - up - 3 * dp).coerceAtLeast(0f), size.height, w, shown[i])
        }
    }
}

private fun dimmed(c: CordColors, only: Int?, i: Int, ground: Color) =
    if (only == null || only == i) c else lerpCord(c, ground)

/** Who draws the cords beside a row. */
enum class Lane {
    /** [lanePage] does. */
    PAGE,
    /** The row does, top to bottom. */
    THROUGH,
    /** The row does, and they end at its stop. */
    ENDS,
}

/**
 * A row beside the lanes. [stop] is the lane this row hangs on, with [face] as
 * the plug at [stopAt] from the row's top and a short lead to the text.
 */
@Composable
fun LaneRow(
    lanes: Lanes,
    modifier: Modifier = Modifier,
    stop: Int? = null,
    stopAt: Dp = 24.dp,
    only: Int? = null,
    gutter: Dp = Lanes.Gutter,
    faceSize: Dp = 32.dp,
    lane: Lane = Lane.PAGE,
    face: @Composable BoxScope.() -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val ground = LocalBoard.current.ground
    Box(
        modifier.fillMaxWidth().drawWithCache {
            val w = lanes.width.toPx()
            val y = stopAt.toPx()
            val lead = 4.dp.toPx()
            val shown = lanes.cords.mapIndexed { i, c -> dimmed(c, only, i, ground) }
            val hung = stop?.let { dimmed(if (it >= 0) lanes.cords[it] else WhiteCord, only, it, ground) }
            onDrawBehind {
                if (lane != Lane.PAGE) for (i in shown.indices) {
                    drawLane(lanes.x(i).toPx(), 0f, if (lane == Lane.THROUGH) size.height + 1 else y, w, shown[i])
                }
                if (stop != null && hung != null) {
                    val from = if (stop >= 0) lanes.x(stop).toPx() else lanes.x(0).toPx()
                    drawLine(hung.base, Offset(from, y), Offset(gutter.toPx() - 8.dp.toPx(), y), lead, StrokeCap.Round)
                }
            }
        },
    ) {
        if (stop != null) Box(Modifier.offset(x = lanes.x(stop.coerceAtLeast(0)) - faceSize / 2, y = stopAt - faceSize / 2), content = face)
        Box(Modifier.padding(start = gutter), content = content)
    }
}
