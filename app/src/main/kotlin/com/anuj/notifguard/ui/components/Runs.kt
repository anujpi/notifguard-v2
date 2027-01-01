package com.anuj.notifguard.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.ui.theme.CordColors
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.Rubber
import com.anuj.notifguard.ui.theme.SharedCord
import com.anuj.notifguard.ui.theme.StrangerCord
import com.anuj.notifguard.ui.theme.cord
import kotlin.math.cos
import kotlin.math.sin

/** Everyone else's cords, pouring out of the camera and off the right edge above the words. */
class Strangers internal constructor(density: Density, private val camera: Offset, private val right: Float) {
    private val dp = density.density
    private val stroke = CordStroke(9 * dp)
    private val paths = List(COUNT) { Path() }
    private val whole = Path()
    private val measure = PathMeasure()

    /** @param out 0..1, how much of them has come out */
    fun draw(scope: DrawScope, out: Float, sway: Float = 0f) {
        if (out <= 0.001f) return
        for (i in 0 until COUNT) {
            val t = i / (COUNT - 1f)
            val end = (46 + 52 * t) * dp
            whole.rewind()
            whole.moveTo(camera.x, camera.y)
            whole.cubicTo(camera.x + (30 - 26 * t) * dp + sway, end + (4 + 26 * t) * dp, right - (110 - 30 * t) * dp + sway, end - 26 * dp, right + 16 * dp, end)
            measure.setPath(whole, false)
            paths[i].rewind()
            // Each one starts a little after the one above it.
            val grown = (out * 1.6f - 0.6f * t).coerceIn(0f, 1f)
            if (grown > 0f) measure.getSegment(0f, measure.length * grown, paths[i], true)
        }
        with(scope) {
            drawCordShadow(paths[COUNT - 1], stroke)
            for (i in COUNT - 1 downTo 0) drawCord(paths[i], StrangerCord, stroke, lift = 0f)
        }
    }

    companion object {
        private const val COUNT = 5
        /** Words start below this. */
        val Bottom = 112.dp
    }
}

/** [Strangers] on their own, for a page without people. */
fun Modifier.strangers(camera: Camera, out: () -> Float): Modifier = drawWithCache {
    val crowd = Strangers(this, Offset(camera.x.toPx(), camera.y.toPx()), size.width)
    onDrawBehind { crowd.draw(this, out()) }
}

/** One cord on the patch board. [plugged] false leaves the plug hanging beside its socket. */
@Immutable
data class PatchCord(val id: Long, val colors: CordColors, val group: Boolean = false, val plugged: Boolean = true)

/**
 * The cords of a whole page, top to bottom in the order of their sockets. Each is one line from the camera to
 * its own socket: across to the right edge, down in a bundle with the others, and off it at its row.
 *
 * Put [patch] on the scrolled column and [patchSocket] on the empty space at the end of each row.
 */
@Stable
class Patch internal constructor(val cords: List<PatchCord>) {
    internal val n = cords.size
    /** Cords lie closer as there are more of them, so the bundle is never wider than [Bundle]. */
    internal val thick = if (n <= 4) 7f else if (n <= 7) 6f else 5f
    internal val pitch = if (n <= 1) 0f else minOf(thick + 0.5f, (Bundle.value - thick) / (n - 1))
    internal val at = FloatArray(n) { Float.NaN }
    private val spots = arrayOfNulls<LayoutCoordinates>(n)
    private var root: LayoutCoordinates? = null
    /** Read by the drawing, so it follows a row that moved. */
    internal var placed by mutableIntStateOf(0)
        private set

    internal fun root(c: LayoutCoordinates) {
        root = c
        for (i in 0 until n) find(i)
    }

    internal fun spot(i: Int, c: LayoutCoordinates) {
        spots[i] = c
        find(i)
    }

    private fun find(i: Int) {
        val spot = spots[i]?.takeIf { it.isAttached } ?: return
        val y = (root?.takeIf { it.isAttached } ?: return).localPositionOf(spot, Offset(0f, spot.size.height / 2f)).y
        if (y != at[i]) {
            at[i] = y
            placed++
        }
    }

    companion object {
        internal val Bundle = 24.dp
        internal val Margin = 8.dp
        /** Keep this much free at the right of a page with a bundle running down it. */
        val Room = Bundle + Margin + 12.dp
        /** And this much beside a socket, from the edge of the screen. */
        val SocketRoom = 102.dp
        /** A socket's centre, from the right edge of the screen. */
        val SocketX = 77.dp
        val SocketSize = 28.dp
    }
}

@Composable
fun rememberPatch(cords: List<PatchCord>): Patch = remember(cords) { Patch(cords) }

/** The space for a socket: [Patch.SocketRoom] wide, its centre at the middle of this node's height. */
fun Modifier.patchSocket(patch: Patch, id: Long): Modifier {
    val i = patch.cords.indexOfFirst { it.id == id }
    return if (i < 0) this else onGloballyPositioned { patch.spot(i, it) }
}

/**
 * @param crowded 0..1: how much of everyone else's cords has come out of the camera too
 * @param sway moves the slack sideways by this many dp, for a nudge after something changed
 */
fun Modifier.patch(
    patch: Patch,
    camera: Camera,
    rim: Color,
    onYellow: Boolean,
    crowded: () -> Float = { 0f },
    sway: () -> Float = { 0f },
): Modifier = onGloballyPositioned(patch::root).drawWithCache {
    val dp = 1.dp.toPx()
    val n = patch.n
    val stroke = CordStroke(patch.thick * dp)
    val paths = List(n) { Path() }
    val from = Offset(camera.x.toPx(), camera.y.toPx())
    val crowd = Strangers(this, from, size.width)
    val halo = if (onYellow) Rubber else Color.Unspecified
    val unit = 0.62f * dp
    val socket = size.width - Patch.SocketX.toPx()
    val edge = size.width - (Patch.Margin.value + patch.thick / 2) * dp
    onDrawBehind {
        // Only so that a row that moves redraws this.
        if (patch.placed < 0) return@onDrawBehind
        val s = sway() * dp
        crowd.draw(this, crowded(), s)
        for (i in 0 until n) {
            val y = patch.at[i]
            val path = paths[i]
            path.rewind()
            if (y.isNaN()) continue
            val back = n - 1 - i
            val x = edge - back * patch.pitch * dp
            val low = back * patch.pitch * dp
            val turn = minOf(112 * dp + low, y - 54 * dp)
            path.moveTo(from.x, from.y)
            // The first person's cord takes the lowest road and the inside of the bundle, so none ever cross.
            path.cubicTo(from.x + 2 * dp + s, from.y + 66 * dp + low * 1.25f, x + s, from.y + 18 * dp + low * 1.1f, x, turn)
            val seated = patch.cords[i].plugged
            val leave = y - (if (seated) 30 else 52) * dp
            path.lineTo(x, leave)
            val a = if (seated) 0f else LOOSE
            val tx = socket + (if (seated) 0f else LooseX * dp) + cos(a) * (TAIL - 3) * unit
            val ty = y + (if (seated) 0f else LooseY * dp) + sin(a) * (TAIL - 3) * unit
            val reach = (x - tx) * 0.75f + 6 * dp
            path.cubicTo(x, leave + (ty - leave) * 0.6f, tx + cos(a) * reach, ty + sin(a) * reach, tx, ty)
        }
        for (i in 0 until n) drawCordShadow(paths[i], stroke)
        for (i in n - 1 downTo 0) {
            val y = patch.at[i]
            if (y.isNaN()) continue
            val c = patch.cords[i]
            drawSocket(Offset(socket, y), Patch.SocketSize.toPx() / 2, rim)
            val seat = if (c.plugged) Offset(socket, y) else Offset(socket + LooseX * dp, y + LooseY * dp)
            val degrees = if (c.plugged) 0f else LOOSE_DEGREES
            if (halo != Color.Unspecified) drawPlug(seat, c.colors, unit, degrees, c.plugged, halo)
            if (c.group) drawRibbon(paths[i], c.colors, stroke, halo) else drawCord(paths[i], c.colors, stroke, lift = 0f, halo = halo)
            drawPlug(seat, c.colors, unit, degrees, c.plugged)
        }
    }
}

private const val LOOSE_DEGREES = -38f
private const val LOOSE = LOOSE_DEGREES / 180f * 3.1415927f
private const val LooseX = 13f
private const val LooseY = 11f

/**
 * Cords running down the left of a page, one per person, with messages as stops on them.
 * The first is nearest the words. Up to five; with more people, four keep their own and the rest share one.
 */
@Immutable
class Lanes(
    val cords: List<CordColors>,
    private val ids: List<Long>,
    /** Where text starts beside them; the nearest lane keeps its distance from it. */
    val gutter: Dp = if (ids.size == 1) Single else Gutter,
) {
    private val n = cords.size.coerceAtLeast(1)
    private val pitch: Dp = when (n) { 1, 2, 3 -> 20.dp; 4 -> 15.dp; else -> 11.5.dp }
    val width: Dp = when (n) { 1, 2, 3 -> 10.dp; 4 -> 8.dp; else -> 6.5.dp }

    fun x(i: Int): Dp = gutter - 28.dp - pitch * i

    /** The lane they are on, or -1 for someone who was deleted since. */
    fun of(contactId: Long?): Int = ids.indexOf(contactId).coerceAtMost(cords.lastIndex)

    companion object {
        const val MOST = 5
        /** Where text starts beside several lanes. */
        val Gutter = 100.dp
        /** Where text starts beside one. */
        val Single = 72.dp
    }
}

/** @param people whoever wrote last first */
@Composable
fun rememberLanes(people: List<Contact>): Lanes = remember(people.map { it.id to it.aura }) {
    val own = people.map { it.aura.cord }
    Lanes(if (own.size <= Lanes.MOST) own else own.take(Lanes.MOST - 1) + SharedCord, people.map { it.id })
}

/** One lane, for a page about a single cord. Text starts at [Lanes.Single]. */
fun singleLane(cord: CordColors, id: Long = 0) = Lanes(listOf(cord), listOf(id))

/**
 * The lanes of a whole page: from the camera across to the left, then down to the bottom edge. Put it on
 * the page's box, behind the list, so the cords never end where the messages do.
 *
 * @param drop how much lower than usual the bend comes, to clear something above it
 * @param scrolled pixels the page has moved up; the bend goes with it. Anything huge once it is off screen.
 */
fun Modifier.lanePage(lanes: Lanes, camera: Camera, drop: Dp = 0.dp, scrolled: () -> Float = { 0f }): Modifier = drawWithCache {
    val dp = 1.dp.toPx()
    val stroke = CordStroke(lanes.width.toPx(), StrokeCap.Butt)
    val cx = camera.x.toPx()
    val cy = camera.y.toPx()
    val path = Path()
    onDrawBehind {
        val up = scrolled()
        for (i in lanes.cords.indices.reversed()) {
            val x = lanes.x(i).toPx()
            // The leftmost lane takes the highest road, so no two cross.
            val road = cy + 64 * dp + drop.toPx() - (lanes.x(0) - lanes.x(i)).toPx() * 0.8f
            val turn = road + 92 * dp
            path.rewind()
            if (turn > up) {
                path.moveTo(cx, cy - up)
                path.cubicTo(cx - 6 * dp, road - up, x, road - 8 * dp - up, x, turn - up)
            } else path.moveTo(x, -stroke.width)
            path.lineTo(x, size.height + stroke.width)
            drawCord(path, lanes.cords[i], stroke, lift = 0f)
        }
    }
}

/**
 * A row beside the lanes. [stop] is the lane this row is on: its [face] sits on that lane at [stopAt] from the
 * row's top, and the other lanes pass behind it with a gap. Nothing reaches across to the text; the matching
 * colour and the empty rest of the line say who it is.
 */
@Composable
fun LaneRow(
    lanes: Lanes,
    modifier: Modifier = Modifier,
    stop: Int? = null,
    stopAt: Dp = 24.dp,
    faceSize: Dp = 30.dp,
    face: (@Composable BoxScope.() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val ground = LocalBoard.current.ground
    val lane = stop?.coerceAtLeast(0)
    Box(
        modifier.fillMaxWidth().drawWithCache {
            val w = lanes.width.toPx()
            val gap = faceSize.toPx() / 2 + 3.dp.toPx()
            onDrawBehind {
                // A single lane has no neighbours to keep clear of.
                if (lane == null || face == null || lanes.cords.size == 1) return@onDrawBehind
                val at = Offset(lanes.x(lane).toPx(), stopAt.toPx())
                drawCircle(ground, gap, at)
                if (stop >= 0) drawLane(at.x, at.y - gap - w / 2, at.y + gap + w / 2, w, lanes.cords[lane])
            }
        },
    ) {
        if (lane != null && face != null) Box(Modifier.offset(x = lanes.x(lane) - faceSize / 2, y = stopAt - faceSize / 2), content = face)
        Box(Modifier.padding(start = lanes.gutter), content = content)
    }
}
