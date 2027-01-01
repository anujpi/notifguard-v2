package com.anuj.notifguard.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.sqrt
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
    private val stroke = CordStroke(8 * dp)
    private val paths = List(COUNT) { Path() }
    private val whole = Path()
    private val measure = PathMeasure()

    /** @param out 0..1, how much of them has come out */
    fun draw(scope: DrawScope, out: Float, sway: Float = 0f) {
        if (out <= 0.001f) return
        for (i in 0 until COUNT) {
            val t = i / (COUNT - 1f)
            val end = (37 + 39 * t) * dp
            whole.rewind()
            whole.moveTo(camera.x, camera.y)
            whole.cubicTo(camera.x + (30 - 26 * t) * dp + sway, end + (4 + 14 * t) * dp, right - (110 - 30 * t) * dp + sway, end - 20 * dp, right + 16 * dp, end)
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
        private const val COUNT = 4
    }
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
 * @param pulse a light running down one cord, for a message that just came
 * @param grip the plug being pulled about, which is drawn where the finger has it
 */
fun Modifier.patch(
    patch: Patch,
    camera: Camera,
    rim: Color,
    onYellow: Boolean,
    crowded: () -> Float = { 0f },
    sway: () -> Float = { 0f },
    grip: Grip? = null,
    pulse: Pulse? = null,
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
    val loose = Offset(LooseX * dp, LooseY * dp)
    val seats = List(n) { Seat() }
    val measure = PathMeasure()
    val lit = Path()
    val light = Stroke(patch.thick * 0.5f * dp, cap = StrokeCap.Round)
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
            val seated = patch.cords[i].plugged
            val held = grip != null && grip.id == patch.cords[i].id
            val seat = seats[i]
            seat.put(socket, y, if (held) grip!!.at else if (seated) Offset.Zero else loose, loose.getDistance())
            val turn = minOf(112 * dp + low, seat.y - 54 * dp)
            path.moveTo(from.x, from.y)
            // The first person's cord takes the lowest road and the inside of the bundle, so none ever cross.
            path.cubicTo(from.x + 2 * dp + s, from.y + 66 * dp + low * 1.25f, x + s, from.y + 18 * dp + low * 1.1f, x, turn)
            // Loose, the slack leaves the bundle higher up.
            val leave = seat.y - (30 + 37 * seat.out) * dp
            path.lineTo(x, leave)
            val a = LOOSE * seat.out
            val tx = seat.x + cos(a) * (TAIL - 3) * unit
            val ty = seat.y + sin(a) * (TAIL - 3) * unit
            val reach = (x - tx) * 0.75f + 6 * dp
            path.cubicTo(x, leave + (ty - leave) * 0.6f, tx + cos(a) * reach, ty + sin(a) * reach, tx, ty)
        }
        for (i in 0 until n) {
            drawCordShadow(paths[i], stroke)
            if (!patch.at[i].isNaN()) drawSocket(Offset(socket, patch.at[i]), Patch.SocketSize.toPx() / 2, rim)
        }
        fun one(i: Int) {
            if (patch.at[i].isNaN()) return
            val c = patch.cords[i]
            val seat = Offset(seats[i].x, seats[i].y)
            val degrees = LOOSE_DEGREES * seats[i].out
            val seated = seats[i].out < 0.12f
            if (halo != Color.Unspecified) drawPlug(seat, c.colors, unit, degrees, seated, halo)
            if (c.group) drawRibbon(paths[i], c.colors, stroke, halo) else drawCord(paths[i], c.colors, stroke, lift = 0f, halo = halo)
            val t = pulse?.at ?: 1f
            if (t < 1f && pulse?.id == c.id) {
                measure.setPath(paths[i], false)
                val whole = measure.length
                // Its tail catches up with its head in the plug.
                val head = (t * 1.25f).coerceAtMost(1f) * whole
                val tail = ((t * 1.25f - 0.25f).coerceAtLeast(0f)) * whole
                // Brightest at its head. The longer pieces lie over the shorter ones, so there is no seam.
                for (k in 1..10) {
                    lit.rewind()
                    val end = tail + (head - tail) * (k - 1) / 10f
                    if (if (pulse!!.up) measure.getSegment(whole - head, whole - end, lit, true) else measure.getSegment(end, head, lit, true)) drawPath(lit, Color.White, alpha = 0.17f, style = light)
                }
            }
            drawPlug(seat, c.colors, unit, degrees, seated)
        }
        // The one in the hand passes over the rest.
        val top = if (grip?.id == null) -1 else patch.cords.indexOfFirst { it.id == grip.id }
        for (i in n - 1 downTo 0) if (i != top) one(i)
        if (top >= 0) one(top)
    }
}

/** One light down the cord of whoever just wrote. It only follows: the message is on the page already. */
@Stable
class Pulse {
    internal var id by mutableStateOf<Long?>(null)
        private set
    private val run = Animatable(1f)
    internal val at get() = run.value

    /** From the plug to the camera, for what he sends himself. */
    internal var up = false
        private set

    suspend fun send(id: Long, up: Boolean = false) {
        this.id = id
        this.up = up
        run.snapTo(0f)
        run.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }
}

/** Where a plug is, and how far [out] of its socket: 0 in it, 1 as far as it hangs when nobody holds it, or further. */
private class Seat {
    var x = 0f
    var y = 0f
    var out = 0f

    fun put(socket: Float, row: Float, from: Offset, hangs: Float) {
        x = socket + from.x
        y = row + from.y
        out = (from.getDistance() / hangs).coerceAtMost(1f)
    }
}

private const val LOOSE_DEGREES = -38f
private const val LOOSE = LOOSE_DEGREES / 180f * 3.1415927f
internal const val LooseX = 18f
internal const val LooseY = 15f

/**
 * Cords running down the left of a page, one per person, with messages as stops on them.
 * The first is nearest the words. Up to three; with more people, two keep their own and the rest share one. They only pass
 * through, so they are thin and flat; the face on them is what says who it is.
 */
@Immutable
class Lanes(
    val cords: List<CordColors>,
    private val ids: List<Long>,
    /** Where text starts beside them; the nearest lane keeps its distance from it. */
    val gutter: Dp = if (ids.size == 1) Single else Gutter,
) {
    val width: Dp = if (cords.size == 1) 4.dp else 3.5.dp

    fun x(i: Int): Dp = gutter - 28.dp - Pitch * i

    /** The lane they are on, or -1 for someone who was deleted since. */
    fun of(contactId: Long?): Int = ids.indexOf(contactId).coerceAtMost(cords.lastIndex)

    companion object {
        const val MOST = 3
        private val Pitch = 12.dp
        /** Where text starts beside several lanes. */
        val Gutter = 76.dp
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
            val road = cy + 24 * dp + drop.toPx() - (lanes.x(0) - lanes.x(i)).toPx() * 0.5f
            val turn = road + 46 * dp + drop.toPx() * 0.4f
            path.rewind()
            if (turn > up) {
                path.moveTo(cx, cy - up)
                path.cubicTo(cx - 8 * dp, road - up, x, road - 8 * dp - up, x, turn - up)
            } else path.moveTo(x, -stroke.width)
            path.lineTo(x, size.height + stroke.width)
            drawPassing(path, lanes.cords[i], stroke)
        }
    }
}

/**
 * A row beside the lanes. [stop] is the lane this row is on: its [face] sits on that lane at [stopAt] from the
 * row's top, and the other lanes stop short of it on both sides. Nothing reaches across to the text; the matching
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
                if (lane == null || face == null) return@onDrawBehind
                val at = Offset(lanes.x(lane).toPx(), stopAt.toPx())
                // Their own lane isn't touched, or a line would show where it was drawn again.
                for (i in lanes.cords.indices) {
                    val x = lanes.x(i).toPx()
                    val half = gap * gap - (x - at.x) * (x - at.x)
                    if ((i == lane && stop >= 0) || half <= 0f) continue
                    drawLine(ground, Offset(x, at.y - sqrt(half)), Offset(x, at.y + sqrt(half)), w + 2f)
                }
            }
        },
    ) {
        if (lane != null && face != null) Box(Modifier.offset(x = lanes.x(lane) - faceSize / 2, y = stopAt - faceSize / 2), content = face)
        Box(Modifier.padding(start = lanes.gutter), content = content)
    }
}
