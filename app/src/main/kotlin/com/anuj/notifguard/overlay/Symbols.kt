package com.anuj.notifguard.overlay

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

/**
 * A drawing as one line: cubic curves end to end, starting where the neck joins it and, for a
 * closed figure, coming back there. Drawn on a square about 100 across. [back] runs the cord
 * over what is already laid, which can't be seen.
 */
internal class Line(val startX: Float, val startY: Float) {
    /** Each curve as x0, y0, both handles, x1, y1. */
    val curves = ArrayList<FloatArray>()
    private var x = startX
    private var y = startY

    fun curve(ax: Float, ay: Float, bx: Float, by: Float, ex: Float, ey: Float) {
        curves += floatArrayOf(x, y, ax, ay, bx, by, ex, ey)
        x = ex
        y = ey
    }

    fun to(ex: Float, ey: Float) = curve(x + (ex - x) / 3, y + (ey - y) / 3, x + (ex - x) * 2 / 3, y + (ey - y) * 2 / 3, ex, ey)

    /** A circular arc about ([cx], [cy]) from where the line is; degrees, positive is clockwise. */
    fun arc(cx: Float, cy: Float, sweep: Float) {
        val r = hypot(x - cx, y - cy)
        var a = kotlin.math.atan2(y - cy, x - cx)
        val parts = kotlin.math.ceil(kotlin.math.abs(sweep) / 60f).toInt()
        val step = sweep / parts * PI.toFloat() / 180f
        val k = 4f / 3 * tan(step / 4) * r
        repeat(parts) {
            val b = a + step
            curve(
                cx + r * cos(a) - k * sin(a), cy + r * sin(a) + k * cos(a),
                cx + r * cos(b) + k * sin(b), cy + r * sin(b) - k * cos(b),
                cx + r * cos(b), cy + r * sin(b),
            )
            a = b
        }
    }

    /** Back over the curves laid since there were [mark] of them. */
    fun back(mark: Int) {
        for (i in curves.size - 1 downTo mark) {
            val c = curves[i]
            curve(c[4], c[5], c[2], c[3], c[0], c[1])
        }
    }

    /** What has been drawn so far, again on the other side of the upright through the start. */
    fun twin() {
        val drawn = curves.size
        for (i in 0 until drawn) {
            val c = curves[i].copyOf()
            for (k in 0 until 8 step 2) c[k] = 2 * startX - c[k]
            curves += c
        }
        x = curves.last()[6]
        y = curves.last()[7]
    }

    /** The other half of a closed figure: everything so far mirrored and run back to the start. */
    fun mirrored() {
        for (i in curves.size - 1 downTo 0) {
            val c = curves[i]
            fun m(v: Float) = 2 * startX - v
            curve(m(c[4]), c[5], m(c[2]), c[3], m(c[0]), c[1])
        }
    }

    /** A polygon from the start and back to it, each corner turned on a short curve. */
    fun rounded(vararg corners: Float) {
        // corners: x, y, how far from the corner the turn begins.
        var px = startX
        var py = startY
        val n = corners.size / 3
        for (i in 0 until n) {
            val cx = corners[3 * i]
            val cy = corners[3 * i + 1]
            val r = corners[3 * i + 2]
            val nx = if (i == n - 1) startX else corners[3 * i + 3]
            val ny = if (i == n - 1) startY else corners[3 * i + 4]
            val into = hypot(cx - px, cy - py)
            val out = hypot(nx - cx, ny - cy)
            val ax = cx + (px - cx) / into * r
            val ay = cy + (py - cy) / into * r
            val bx = cx + (nx - cx) / out * r
            val by = cy + (ny - cy) / out * r
            to(ax, ay)
            curve(ax + (cx - ax) * 0.7f, ay + (cy - ay) * 0.7f, bx + (cx - bx) * 0.7f, by + (cy - by) * 0.7f, bx, by)
            px = cx
            py = cy
        }
        to(startX, startY)
    }
}

/** How far from the middle two petals meet. */
private const val NOTCH = 33.7f

private fun Line.to(p: Pair<Float, Float>) = to(p.first, p.second)

private fun line(x: Float, y: Float, draw: Line.() -> Unit) = Line(x, y).apply(draw)

private fun polar(degrees: Float, r: Float) = Pair(50 + r * cos(degrees * PI.toFloat() / 180), 50 + r * sin(degrees * PI.toFloat() / 180))

/** A crescent opening up and to the right, hung from its upper horn. */
private fun moon() = line(30.6f, 3.9f) {
    // The outer rim round to the lower horn, then the inner, flatter one back.
    arc(50f, 50f, -253.9f)
    arc(64.1f, 25.2f, 184f)
}

private fun star(): Line {
    val corners = ArrayList<Float>()
    for (i in 1..9) {
        val outer = i % 2 == 0
        val (x, y) = polar(-90f + i * 36f, if (outer) 52f else 25f)
        corners += listOf(x, y, if (outer) 5f else 4f)
    }
    return line(50f, -2f) { rounded(*corners.toFloatArray()) }
}

private fun flame() = line(52f, 0f) {
    curve(54f, 18f, 86f, 34f, 86f, 63f)
    curve(86f, 86f, 70f, 100f, 50f, 100f)
    // The small flame inside, standing on the bottom of the big one.
    curve(36f, 100f, 31f, 91f, 33f, 81f)
    curve(35f, 70f, 47f, 66f, 50f, 51f)
    curve(57f, 62f, 68f, 70f, 68f, 82f)
    curve(68f, 93f, 60f, 100f, 50f, 100f)
    curve(28f, 100f, 14f, 84f, 14f, 63f)
    curve(14f, 47f, 20f, 35f, 22f, 22f)
    curve(28f, 30f, 32f, 38f, 35f, 46f)
    curve(39f, 31f, 53f, 21f, 52f, 0f)
}

/** A filled centre patch, a seam out from each corner and the fork where it meets the next patches. */
private fun ball() = line(50f, 0f) {
    fun spoke(i: Int, r: Float, turn: Float = 0f) = polar(-90f + i * 72f + turn, r)
    to(spoke(0, 20f))
    for (i in 0..4) {
        to(spoke(i, 20f))
        val mark = curves.size
        to(spoke(i, 33f))
        for (side in intArrayOf(-1, 1)) {
            val fork = curves.size
            to(spoke(i, 50f, side * 19f))
            back(fork)
        }
        back(mark)
    }
    to(spoke(0, 20f))
    // Round and round inwards until the patch is solid.
    for (r in floatArrayOf(13f, 6f)) for (i in 0..5) to(spoke(i, r))
    for (r in floatArrayOf(13f, 20f)) to(spoke(0, r))
    to(50f, 0f)
    arc(50f, 50f, 360f)
}

/** A controller: the cross on the left, a button on the right, each let down from the top edge. */
private fun pad() = line(50f, 24f) {
    // Right half of the top edge as far as the button, which hangs there.
    curve(56f, 21f, 62f, 17f, 70f, 16f)
    var mark = curves.size
    to(74f, 32f)
    arc(74f, 40f, 360f)
    back(mark)
    curve(74f, 15.3f, 76f, 15f, 78f, 15f)
    curve(96f, 17f, 101f, 36f, 106f, 58f)
    curve(111f, 80f, 108f, 93f, 96f, 93f)
    curve(84f, 93f, 80f, 70f, 66f, 66f)
    curve(60f, 64f, 55f, 64f, 50f, 64f)
    curve(45f, 64f, 40f, 64f, 34f, 66f)
    curve(20f, 70f, 16f, 93f, 4f, 93f)
    curve(-8f, 93f, -11f, 80f, -6f, 58f)
    curve(-1f, 36f, 4f, 17f, 22f, 15f)
    curve(24f, 15f, 25f, 15.3f, 27f, 16f)
    mark = curves.size
    to(27f, 39f)
    for ((x, y) in listOf(13f to 39f, 41f to 39f, 27f to 53f)) {
        val arm = curves.size
        to(x, y)
        back(arm)
    }
    back(mark)
    curve(37f, 17f, 44f, 21f, 50f, 24f)
}

/** Five equal round petals, one at the bottom, so the neck drops into the notch at the top. */
private fun flower() = line(50f, 50f - NOTCH) {
    to(50f, 39f)
    arc(50f, 50f, 360f)
    to(50f, 50f - NOTCH)
    // Each petal is the outer part of a circle, from one notch to the next.
    for (i in 0..4) {
        val (cx, cy) = polar(-54f + i * 72f, 30f)
        arc(cx, cy, 195.6f)
    }
}

/** Four heart-shaped leaves on one stalk; the neck runs down between the upper two to the middle. */
private fun clover() = line(50f, 50f) {
    for (leaf in intArrayOf(-45, 45, 135, -135)) {
        val c = cos(leaf * PI.toFloat() / 180)
        val s = sin(leaf * PI.toFloat() / 180)
        // [u] out along the leaf, [v] across it.
        fun part(au: Float, av: Float, bu: Float, bv: Float, u: Float, v: Float) =
            curve(50 + au * c - av * s, 50 + au * s + av * c, 50 + bu * c - bv * s, 50 + bu * s + bv * c, 50 + u * c - v * s, 50 + u * s + v * c)
        part(10f, -6f, 24f, -26f, 40f, -22f)
        part(54f, -18f, 51f, -5f, 43f, 0f)
        part(51f, 5f, 54f, 18f, 40f, 22f)
        part(24f, 26f, 10f, 6f, 0f, 0f)
    }
    val mark = curves.size
    curve(50f, 70f, 54f, 88f, 66f, 102f)
    back(mark)
}

/** A mortarboard: the board, the cap under it and the tassel off its right corner. */
private fun cap() = line(50f, 8f) {
    curve(52f, 8f, 53f, 9f, 55f, 10f)
    to(96f, 29f)
    curve(101f, 31f, 101f, 33f, 96f, 35f)
    var mark = curves.size
    // The tassel.
    curve(95f, 45f, 95f, 55f, 95f, 62f)
    curve(89f, 70f, 88f, 82f, 95f, 82f)
    curve(102f, 82f, 101f, 70f, 95f, 62f)
    back(mark)
    to(78f, 43f)
    mark = curves.size
    to(78f, 67f)
    curve(78f, 74f, 65f, 81f, 50f, 81f)
    curve(35f, 81f, 22f, 74f, 22f, 67f)
    to(22f, 43f)
    back(mark)
    to(55f, 54f)
    curve(52f, 55.5f, 48f, 55.5f, 45f, 54f)
    to(4f, 35f)
    curve(-1f, 33f, -1f, 31f, 4f, 29f)
    to(45f, 10f)
    curve(47f, 9f, 48f, 8f, 50f, 8f)
}

/** A cricket bat held by the end of its handle, with the ball just off its face. */
private fun bat(): Line {
    val lean = 34f * PI.toFloat() / 180
    val c = cos(lean)
    val s = sin(lean)
    // [along] from the end of the handle towards the toe, [across] positive to the lower right.
    fun x(along: Float, across: Float) = 70 - along * s + across * c
    fun y(along: Float, across: Float) = along * c + across * s
    return line(x(0f, 0f), y(0f, 0f)) {
        fun part(a: Float, b: Float, d: Float, e: Float, f: Float, g: Float) = curve(x(a, b), y(a, b), x(d, e), y(d, e), x(f, g), y(f, g))
        part(0f, 3f, 2f, 3.5f, 5f, 3.5f)
        to(x(34f, 3.5f), y(34f, 3.5f))
        part(38f, 3.5f, 40f, 4f, 42f, 5.5f)
        to(x(53f, 12.5f), y(53f, 12.5f))
        part(55f, 14f, 56f, 14f, 58f, 14f)
        to(x(70f, 14f), y(70f, 14f))
        // The ball, touching the blade.
        arc(x(70f, 27.5f), y(70f, 27.5f), 360f)
        to(x(105f, 14f), y(105f, 14f))
        part(112f, 14f, 113f, 6f, 113f, 0f)
        part(113f, -6f, 112f, -14f, 105f, -14f)
        to(x(58f, -14f), y(58f, -14f))
        part(56f, -14f, 55f, -14f, 53f, -12.5f)
        to(x(42f, -5.5f), y(42f, -5.5f))
        part(40f, -4f, 38f, -3.5f, 34f, -3.5f)
        to(x(5f, -3.5f), y(5f, -3.5f))
        part(2f, -3.5f, 0f, -3f, 0f, 0f)
    }
}

private fun headphones() = line(50f, 6f) {
    curve(64f, 8f, 91f, 19f, 91f, 56f)
    curve(97f, 56f, 101f, 62f, 101f, 69f)
    to(101f, 79f)
    curve(101f, 88f, 95f, 93f, 88f, 93f)
    curve(80f, 93f, 74f, 88f, 74f, 79f)
    to(74f, 69f)
    curve(74f, 61f, 80f, 56f, 91f, 56f)
    back(0)
    twin()
}

/** A cat's head: pointed ears, two whiskers a side. */
private fun cat() = line(50f, 29f) {
    curve(55f, 28f, 61f, 23f, 68f, 23f)
    to(83f, 7f)
    curve(88f, 2f, 92f, 3f, 92f, 10f)
    to(91f, 40f)
    curve(95f, 46f, 96f, 52f, 96f, 58f)
    var mark = curves.size
    to(116f, 53f)
    back(mark)
    curve(96f, 63f, 95f, 68f, 93f, 72f)
    mark = curves.size
    to(113f, 78f)
    back(mark)
    curve(85f, 88f, 68f, 94f, 50f, 94f)
    mirrored()
}

/** What the editor offers, and how each is drawn. An emoji without a drawing here can't be suggested. */
private val drawings: Map<String, () -> Line> = linkedMapOf(
    "🌙" to ::moon,
    "⭐" to ::star,
    "🔥" to ::flame,
    "⚽" to ::ball,
    "🎮" to ::pad,
    "🌸" to ::flower,
    "🍀" to ::clover,
    "🎓" to ::cap,
    "🏏" to ::bat,
    "🎧" to ::headphones,
    "🐱" to ::cat,
)

val suggestedSymbols: List<String> = drawings.keys.toList()

internal fun handDrawn(symbol: String): Line? = drawings[symbol.replace("\uFE0F", "")]?.invoke()
