package com.anuj.notifguard.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val SIDE = 480
/** Half the resting cord's width, on the traced picture. */
private const val GAP = 13
private const val KEEP = 200
private const val STEPS = 16

/**
 * The line that draws [symbol], as x,y pairs on any scale, starting where the neck joins it: the
 * drawing made by hand for the ones the editor offers, otherwise the outline of the emoji he typed.
 * Null when that outline would not look like anything, and the plain loop is tied instead.
 */
fun sampleSymbol(symbol: String?): FloatArray? {
    if (symbol.isNullOrBlank()) return null
    return traced.getOrPut(symbol) { Traced(handDrawn(symbol)?.points() ?: trace(symbol)) }.line
}

private class Traced(val line: FloatArray?)

/** Lines already found. Nobody has more than a handful of symbols. */
private val traced = ConcurrentHashMap<String, Traced>()

private fun Line.points(): FloatArray {
    val out = FloatArray(2 + curves.size * STEPS * 2)
    out[0] = startX
    out[1] = startY
    var at = 2
    for (c in curves) for (step in 1..STEPS) {
        val t = step / STEPS.toFloat()
        val u = 1 - t
        for (k in 0..1) out[at++] = u * u * u * c[k] + 3 * u * u * t * c[2 + k] + 3 * u * t * t * c[4 + k] + t * t * t * c[6 + k]
    }
    return out
}

private fun trace(symbol: String): FloatArray? {
    val bitmap = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = SIDE * 0.7f; textAlign = Paint.Align.CENTER }
    Canvas(bitmap).drawText(symbol, SIDE / 2f, SIDE / 2f - (paint.ascent() + paint.descent()) / 2, paint)
    val pixels = IntArray(SIDE * SIDE).also { bitmap.getPixels(it, 0, SIDE, 0, 0, SIDE, SIDE) }
    bitmap.recycle()
    val solid = BooleanArray(SIDE * SIDE) { (pixels[it] ushr 24) > 128 }
    // Grown and shrunk again, so a notch too narrow for the cord closes up; then the other way
    // round, so a spike too thin for it goes.
    val closed = grown(grown(solid, GAP, true), GAP, false)
    return outline(grown(grown(closed, GAP / 2, false), GAP / 2, true))
}

/** Every pixel within [by] of a [value] pixel becomes [value]. Distance is chamfer 3-4. */
private fun grown(mask: BooleanArray, by: Int, value: Boolean): BooleanArray {
    val far = 1 shl 20
    val d = IntArray(mask.size) { if (mask[it] == value) 0 else far }
    fun pass(order: IntProgression, sign: Int) {
        for (p in order) {
            val x = p % SIDE
            val y = p / SIDE
            val px = x - sign
            val py = y - sign
            var best = d[p]
            if (px in 0 until SIDE) best = minOf(best, d[y * SIDE + px] + 3)
            if (py in 0 until SIDE) {
                best = minOf(best, d[py * SIDE + x] + 3)
                if (px in 0 until SIDE) best = minOf(best, d[py * SIDE + px] + 4)
                if (x + sign in 0 until SIDE) best = minOf(best, d[py * SIDE + x + sign] + 4)
            }
            d[p] = best
        }
    }
    pass(0 until SIDE * SIDE, 1)
    pass(SIDE * SIDE - 1 downTo 0, -1)
    return BooleanArray(mask.size) { if (d[it] <= by * 3) value else !value }
}

private fun outline(solid: BooleanArray): FloatArray? {
    // The biggest connected part.
    val part = IntArray(solid.size)
    val queue = IntArray(solid.size)
    var best = 0
    var bestSize = 0
    var total = 0
    var parts = 0
    for (seed in solid.indices) {
        if (!solid[seed] || part[seed] != 0) continue
        parts++
        var read = 0
        var write = 0
        part[seed] = parts
        queue[write++] = seed
        while (read < write) {
            val p = queue[read++]
            val px = p % SIDE
            val py = p / SIDE
            for (dy in -1..1) for (dx in -1..1) {
                val nx = px + dx
                val ny = py + dy
                if (nx !in 0 until SIDE || ny !in 0 until SIDE) continue
                val q = ny * SIDE + nx
                if (solid[q] && part[q] == 0) {
                    part[q] = parts
                    queue[write++] = q
                }
            }
        }
        total += write
        if (write > bestSize) {
            bestSize = write
            best = parts
        }
    }
    // Too little, or scattered bits none of which is the picture.
    if (bestSize < SIDE * SIDE / 25 || bestSize < total * 0.6f) return null

    fun inside(x: Int, y: Int) = x in 0 until SIDE && y in 0 until SIDE && part[y * SIDE + x] == best
    val start = part.indexOfFirst { it == best }
    val dx = intArrayOf(1, 1, 0, -1, -1, -1, 0, 1)
    val dy = intArrayOf(0, 1, 1, 1, 0, -1, -1, -1)
    var x = start % SIDE
    var y = start / SIDE
    var from = 4
    val xs = ArrayList<Float>()
    val ys = ArrayList<Float>()
    // Walk the edge, always turning as far outwards as there is still shape.
    var firstMove = -1
    for (step in 0 until SIDE * SIDE) {
        var move = -1
        for (turn in 1..8) {
            val d = (from + turn) % 8
            if (inside(x + dx[d], y + dy[d])) {
                move = d
                break
            }
        }
        if (move < 0) return null
        if (x == start % SIDE && y == start / SIDE) {
            if (firstMove < 0) firstMove = move else if (move == firstMove) break
        }
        xs += x.toFloat()
        ys += y.toFloat()
        x += dx[move]
        y += dy[move]
        from = (move + 4) % 8
    }
    return smooth(xs, ys, bestSize)
}

/** Even points along the edge, then each averaged with its neighbours by distance along it. */
private fun smooth(xs: List<Float>, ys: List<Float>, area: Int): FloatArray? {
    val n = xs.size
    if (n < KEEP) return null
    val length = FloatArray(n + 1)
    for (i in 1..n) length[i] = length[i - 1] + hypot(xs[i % n] - xs[i - 1], ys[i % n] - ys[i - 1])
    val ex = FloatArray(KEEP)
    val ey = FloatArray(KEEP)
    var k = 0
    for (i in 0 until KEEP) {
        val along = length[n] * i / KEEP
        while (length[k + 1] < along) k++
        val t = (along - length[k]) / (length[k + 1] - length[k]).coerceAtLeast(0.001f)
        ex[i] = mix(xs[k], xs[(k + 1) % n], t)
        ey[i] = mix(ys[k], ys[(k + 1) % n], t)
    }
    // Wide enough that pixel steps, flats and small lumps all go.
    val spread = KEEP * 0.016f
    val reach = (spread * 2.5f).roundToInt()
    val sx = FloatArray(KEEP)
    val sy = FloatArray(KEEP)
    for (i in 0 until KEEP) {
        var wx = 0f
        var wy = 0f
        var w = 0f
        for (j in -reach..reach) {
            val g = exp(-(j * j) / (2 * spread * spread))
            val at = (i + j + KEEP) % KEEP
            wx += ex[at] * g
            wy += ey[at] * g
            w += g
        }
        sx[i] = wx / w
        sy[i] = wy / w
    }
    var perimeter = 0f
    var top = 0
    for (i in 0 until KEEP) {
        val j = (i + 1) % KEEP
        perimeter += hypot(sx[j] - sx[i], sy[j] - sy[i])
        if (sy[i] < sy[top]) top = i
    }
    // A line this long for the area it holds is a scribble at any size.
    if (perimeter * perimeter > area * 45f) return null
    // An outline that hardly bends inwards is a lump: an elephant, a rocket and an apple all come out alike.
    if (area(sx, sy) > hull(sx, sy) * 0.81f) return null
    // Two stretches of the line that all but touch would run into one lump.
    val step = perimeter / KEEP
    for (i in 0 until KEEP) for (j in i + 1 until KEEP) {
        val apart = minOf(j - i, KEEP - (j - i)) * step
        if (apart > GAP * 9 && hypot(sx[i] - sx[j], sy[i] - sy[j]) < GAP * 1.5f) return null
    }
    // The cord lifts the top into a small peak, so it runs into the outline instead of across it.
    val lift = perimeter * 0.022f
    val shoulder = 12f
    val line = FloatArray((KEEP + 1) * 2)
    for (i in 0..KEEP) {
        val at = (top + i) % KEEP
        val near = (1 - minOf(i, KEEP - i) / shoulder).coerceAtLeast(0f)
        line[2 * i] = sx[at]
        line[2 * i + 1] = sy[at] - lift * near * near
    }
    return line
}

private fun area(x: FloatArray, y: FloatArray, n: Int = x.size): Float {
    var twice = 0f
    for (i in 0 until n) twice += x[i] * y[(i + 1) % n] - x[(i + 1) % n] * y[i]
    return abs(twice) / 2
}

/** The area inside a rubber band stretched round the points. */
private fun hull(x: FloatArray, y: FloatArray): Float {
    val order = x.indices.sortedWith(compareBy({ x[it] }, { y[it] }))
    val hx = FloatArray(x.size * 2)
    val hy = FloatArray(x.size * 2)
    var n = 0
    // Along one side and back along the other, dropping every point the band would skip.
    for (side in listOf(order, order.asReversed())) {
        val first = n
        for (i in side) {
            while (n >= first + 2 && (hx[n - 1] - hx[n - 2]) * (y[i] - hy[n - 2]) <= (hy[n - 1] - hy[n - 2]) * (x[i] - hx[n - 2])) n--
            hx[n] = x[i]
            hy[n++] = y[i]
        }
        n--
    }
    return area(hx, hy, n)
}
