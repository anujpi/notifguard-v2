package com.anuj.notifguard.overlay

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.TAIL
import com.anuj.notifguard.ui.components.TAIL_WIDTH
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.components.drawPlug
import com.anuj.notifguard.ui.theme.CordColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/** Plug units per dp. */
private const val UNIT = 0.85f
private const val SECONDS = 2f
private const val RATE = 120
private const val FRAMES = (SECONDS * RATE).toInt() + 1
private const val NODES = 30

private const val CLICK = 0.64f
/** What is left hanging from the plug at the end. */
private const val TAIL_LENGTH = 32f

/** Where the plug's seat is, in dp from the camera: progress, x, y, degrees. */
private val FLIGHT = floatArrayOf(
    0.00f, 214f, 118f, -8f,
    0.14f, 138f, 104f, 4f,
    0.29f, 48f, 82f, 30f,
    0.39f, -26f, 38f, 82f,
    0.47f, -16f, 50f, 108f,
    0.56f, 2f, 36f, 88f,
    0.605f, 0f, 43f, 90f,
)

/**
 * The whole throw, worked out once: a weighted cord dragged behind the plug, then let go of and
 * drawn up behind it. Frames only read it back, so any progress can be shown on its own.
 */
internal class PlugInScene(s: Stage) {
    private val nodes = FloatArray(FRAMES * NODES * 2)
    val strand = Strand(NODES)
    val stroke = CordStroke(TAIL_WIDTH * UNIT * s.dp)
    private val edge = s.width / (2 * s.dp)

    private var seatX = 0f
    private var seatY = 0f
    var degrees = 0f
        private set

    init {
        simulate()
    }

    /** Sets [seatX], [seatY] and [degrees] for [p]. */
    private fun pose(p: Float) {
        val n = FLIGHT.size / 4
        if (p >= CLICK) {
            val since = (p - CLICK) * SECONDS
            seatX = 0f
            // The kick: it hits home, jumps back and stops.
            seatY = 3.2f * exp(-since / 0.07f) * sin(since * 2 * PI.toFloat() / 0.15f)
            degrees = 90f
            return
        }
        val last = FLIGHT[(n - 1) * 4]
        if (p >= last) {
            val t = p.span(last, CLICK, easeIn)
            seatX = 0f
            seatY = FLIGHT[(n - 1) * 4 + 2] * (1 - t)
            degrees = 90f
            return
        }
        var passed = 0
        while (passed < n - 2 && p > FLIGHT[(passed + 1) * 4]) passed++
        val k = passed
        val t0 = FLIGHT[k * 4]
        val t1 = FLIGHT[(k + 1) * 4]
        val h = t1 - t0
        val u = (p - t0) / h
        // A cubic through the keys, so the plug never changes speed abruptly.
        fun channel(c: Int): Float {
            // It starts just off the right edge, however wide the screen is.
            fun v(i: Int) = if (c == 1 && i == 0) edge + 22f else if (c == 1 && i == 1) edge * 0.72f else FLIGHT[i * 4 + c]
            fun slope(i: Int): Float = if (i <= 0 || i >= n - 1) 0f else (v(i + 1) - v(i - 1)) / (FLIGHT[(i + 1) * 4] - FLIGHT[(i - 1) * 4])
            val m0 = if (k == 0 && c == 1) (v(1) - v(0)) / h else slope(k)
            val u2 = u * u
            val u3 = u2 * u
            return (2 * u3 - 3 * u2 + 1) * v(k) + (u3 - 2 * u2 + u) * h * m0 + (-2 * u3 + 3 * u2) * v(k + 1) + (u3 - u2) * h * slope(k + 1)
        }
        seatX = channel(1)
        seatY = channel(2)
        degrees = channel(3)
    }

    private fun simulate() {
        val x = FloatArray(NODES)
        val y = FloatArray(NODES)
        val ox = FloatArray(NODES)
        val oy = FloatArray(NODES)
        val anchorX = edge + 110f
        val anchorY = 66f
        val dt = 1f / (RATE * 2)
        var length = 0f
        fun pin(): Pair<Float, Float> {
            val a = degrees * PI.toFloat() / 180f
            val ax = cos(a)
            val ay = sin(a)
            val seg = length / (NODES - 1)
            x[0] = seatX + ax * (TAIL - 4) * UNIT
            y[0] = seatY + ay * (TAIL - 4) * UNIT
            x[1] = x[0] + ax * seg
            y[1] = y[0] + ay * seg
            return ax to ay
        }
        /** The cord is paid out from the edge so there is always about this much slack in it. */
        fun fed(p: Float): Float {
            val a = degrees * PI.toFloat() / 180f
            val reach = hypot(anchorX - seatX - cos(a) * (TAIL - 4) * UNIT, anchorY - seatY - sin(a) * (TAIL - 4) * UNIT)
            return reach + mix(36f, 58f, p.span(0f, 0.4f))
        }
        pose(0f)
        length = fed(0f)
        pin()
        for (i in 2 until NODES) {
            val t = i / (NODES - 1f)
            x[i] = mix(x[1], anchorX, t)
            y[i] = mix(y[1], anchorY, t) + 50f * sin(t * PI.toFloat())
        }
        x.copyInto(ox)
        y.copyInto(oy)

        fun step(p: Float) {
            pose(p)
            // Home: the cord comes free of the edge and is drawn up into a short tail.
            val held = p < CLICK + 0.04f
            if (held) length += (fed(p) - length) * 0.08f else length += (mix(length, TAIL_LENGTH, p.span(CLICK + 0.04f, 0.9f, easeInOut)) - length) * 0.08f
            val seg = length / (NODES - 1)
            pin()
            val drag = if (p < CLICK) 0.975f else mix(0.986f, 0.955f, p.span(0.82f, 0.95f))
            val end = if (held) NODES - 1 else NODES
            if (held) {
                x[NODES - 1] = anchorX
                y[NODES - 1] = anchorY
            }
            for (i in 2 until end) {
                val vx = (x[i] - ox[i]) * drag
                val vy = (y[i] - oy[i]) * drag
                ox[i] = x[i]
                oy[i] = y[i]
                x[i] += vx
                y[i] += vy + 1900f * dt * dt
            }
            fun keep(i: Int, j: Int, rest: Float, stiffness: Float, pushOnly: Boolean) {
                val wi = if (i < 2 || (held && i == NODES - 1)) 0f else 1f
                val wj = if (j < 2 || (held && j == NODES - 1)) 0f else 1f
                if (wi + wj == 0f) return
                val dx = x[j] - x[i]
                val dy = y[j] - y[i]
                val d = hypot(dx, dy).coerceAtLeast(0.001f)
                if (pushOnly && d >= rest) return
                val f = (d - rest) / d * stiffness / (wi + wj)
                x[i] += dx * f * wi
                y[i] += dy * f * wi
                x[j] -= dx * f * wj
                y[j] -= dy * f * wj
            }
            repeat(40) {
                for (i in 0 until NODES - 1) keep(i, i + 1, seg, 1f, false)
                // Stiffest where it leaves the plug, as if it had a boot there.
                for (i in 0 until 9) keep(i, i + 2, seg * 1.995f, 0.5f * (1f - i / 9f), true)
                // A cord resists being folded, which is what keeps its curves round.
                for (i in 0 until NODES - 3) keep(i, i + 3, seg * 2.94f, 0.12f, true)
                for (i in 0 until NODES - 6) keep(i, i + 6, seg * 5.5f, 0.03f, true)
            }
        }

        repeat(RATE * 2) { step(0f) }
        x.copyInto(ox)
        y.copyInto(oy)
        for (f in 0 until FRAMES) {
            val p = f / (FRAMES - 1f)
            if (f > 0) {
                step(p - 0.5f / (FRAMES - 1))
                step(p)
            }
            val rest = p.span(0.86f, 0.99f, easeInOut)
            for (i in 0 until NODES) {
                val t = i / (NODES - 1f)
                // At rest the tail drops from the plug and leans a little.
                val rx = 7f * t * t
                val ry = (TAIL - 4) * UNIT + TAIL_LENGTH * t
                nodes[(f * NODES + i) * 2] = mix(x[i], rx, rest)
                nodes[(f * NODES + i) * 2 + 1] = mix(y[i], ry, rest)
            }
        }
    }

    /** Lays the cord out for [p] and returns the plug's seat in pixels. */
    fun seat(s: Stage, p: Float): Offset {
        val at = p.coerceIn(0f, 1f) * (FRAMES - 1)
        val f = at.toInt().coerceAtMost(FRAMES - 2)
        val t = at - f
        for (i in 0 until NODES) {
            val a = (f * NODES + i) * 2
            val b = a + NODES * 2
            strand.x[i] = s.px(mix(nodes[a], nodes[b], t))
            strand.y[i] = s.py(mix(nodes[a + 1], nodes[b + 1], t))
        }
        pose(p)
        return Offset(s.px(seatX), s.py(seatY))
    }
}

/** A cord swings in from the right, misses the camera, finds it and clicks home. */
internal fun DrawScope.drawPlugIn(progress: Float, s: Stage, colors: CordColors) {
    val scene = s.plugIn
    val seat = scene.seat(s, progress)
    val home = progress >= CLICK - 0.005f
    val path = scene.strand.path()
    // Once home nothing shows above the socket, including the white edge that would frame the camera.
    clipRect(s.holeX - s.width, if (home) s.holeY else -size.height, s.holeX + s.width, s.height) {
        // The plug's white edge goes under the cord, or it would cut a line across where they join.
        drawPlug(seat, colors, UNIT * s.dp, scene.degrees, seated = home, halo = Color.White)
        drawCord(path, colors, scene.stroke, lift = 0f, halo = Color.White)
        drawPlug(seat, colors, UNIT * s.dp, scene.degrees, seated = home)
    }
    drawHole(s)
    click(progress.span(CLICK, CLICK + 0.14f), s, colors)
}

/** Four short marks thrown out by the plug going home. */
private fun DrawScope.click(t: Float, s: Stage, colors: CordColors) {
    if (t <= 0f || t >= 1f) return
    val d = s.dp
    val near = mix(13f, 24f, easeOut.transform(t))
    val far = near + 12f * (1 - t * t)
    for (side in -1..1 step 2) for (i in 0..1) {
        val ux = side * if (i == 0) 0.98f else 0.8f
        val uy = if (i == 0) -0.06f else 0.6f
        val from = Offset(s.holeX + ux * near * d, s.holeY + uy * near * d)
        val to = Offset(s.holeX + ux * far * d, s.holeY + uy * far * d)
        drawLine(Color.White, from, to, 6.4f * d, StrokeCap.Round)
        drawLine(colors.shade, from, to, 4.2f * d, StrokeCap.Round)
        drawLine(colors.base, from, to, 2.6f * d, StrokeCap.Round)
    }
}
