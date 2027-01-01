package com.anuj.notifguard.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.theme.CordColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

private const val SECONDS = 2.2f
private const val POINTS = 220
private const val DRAWN = 0.68f

/** Where the drawing starts under the camera, how big it is drawn, and how small it is pulled. */
private const val TOP = 34f
private const val TALL = 150f
private const val WIDE = 180f
private const val SMALL_TOP = 25f
private const val SMALL = 0.31f

private const val WIDTH = 8.5f
private const val SMALL_WIDTH = 4.6f
private const val GAUGES = 12

/** A loose overhand loop: down from the camera, once round, across itself and away. x, y in dp. */
private val LOOP = floatArrayOf(
    0f, 0f, 0f, 22f, 3f, 46f, 14f, 72f, 36f, 98f, 55f, 122f, 55f, 148f, 36f, 167f, 6f, 173f,
    -28f, 167f, -50f, 149f, -53f, 125f, -38f, 106f, -10f, 96f, 22f, 97f, 50f, 106f, 70f, 123f, 80f, 148f, 80f, 170f,
)

internal class DrawScene(s: Stage) {
    val strand = Strand(POINTS)
    val over = Strand(POINTS)
    /** The line in dp from the camera. */
    private val x = FloatArray(POINTS)
    private val y = FloatArray(POINTS)
    /** Points either side of the place the line crosses itself, or -1. */
    var crossFrom = -1
        private set
    var crossTo = -1
        private set
    val strokes = Array(GAUGES) { CordStroke(mix(WIDTH, SMALL_WIDTH, it / (GAUGES - 1f)) * s.dp) }
    val bridges = Array(GAUGES) { Bridge(mix(WIDTH, SMALL_WIDTH, it / (GAUGES - 1f)) * s.dp) }

    init {
        val shape = s.shape
        if (shape == null) {
            resample(spline(LOOP))
            findCrossing()
        } else {
            outline(shape)
        }
    }

    private fun outline(shape: FloatArray) {
        val n = shape.size / 2
        var minX = 1f
        var maxX = -1f
        var minY = 1f
        var maxY = -1f
        for (i in 0 until n) {
            minX = minOf(minX, shape[2 * i])
            maxX = maxOf(maxX, shape[2 * i])
            minY = minOf(minY, shape[2 * i + 1])
            maxY = maxOf(maxY, shape[2 * i + 1])
        }
        val scale = minOf(TALL / (maxY - minY), WIDE / (maxX - minX))
        // The outline's first point is its highest; it is hung straight under the camera.
        val startX = shape[0]
        val shift = ((minX + maxX) / 2 - startX) * scale
        val line = ArrayList<Float>()
        // The neck leaves the camera downwards and arrives running the way the outline sets off.
        val startAt = -shift.coerceIn(-40f, 40f)
        for (i in 0..16) {
            val t = i / 16f
            val u = 1 - t
            line += 3 * u * t * t * (startAt - 18f) + t * t * t * startAt
            line += 3 * u * u * t * TOP * 0.45f + 3 * u * t * t * (TOP - 8f) + t * t * t * TOP
        }
        for (i in 1..n) {
            val k = i % n
            line += startAt + (shape[2 * k] - startX) * scale
            line += TOP + (shape[2 * k + 1] - minY) * scale
        }
        resample(line.toFloatArray())
    }

    private fun resample(line: FloatArray) {
        val n = line.size / 2
        val length = FloatArray(n)
        for (i in 1 until n) length[i] = length[i - 1] + hypot(line[2 * i] - line[2 * i - 2], line[2 * i + 1] - line[2 * i - 1])
        var k = 0
        for (i in 0 until POINTS) {
            val at = length[n - 1] * i / (POINTS - 1)
            while (k < n - 2 && length[k + 1] < at) k++
            val t = ((at - length[k]) / (length[k + 1] - length[k]).coerceAtLeast(0.001f)).coerceIn(0f, 1f)
            x[i] = mix(line[2 * k], line[2 * k + 2], t)
            y[i] = mix(line[2 * k + 1], line[2 * k + 3], t)
        }
    }

    private fun spline(keys: FloatArray): FloatArray {
        val n = keys.size / 2
        val out = ArrayList<Float>()
        for (i in 0 until n - 1) for (step in 0 until 12) {
            val t = step / 12f
            for (c in 0..1) {
                val p0 = keys[2 * maxOf(i - 1, 0) + c]
                val p1 = keys[2 * i + c]
                val p2 = keys[2 * (i + 1) + c]
                val p3 = keys[2 * minOf(i + 2, n - 1) + c]
                out += 0.5f * (2 * p1 + (p2 - p0) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (3 * p1 - p0 - 3 * p2 + p3) * t * t * t)
            }
        }
        out += keys[2 * n - 2]
        out += keys[2 * n - 1]
        return out.toFloatArray()
    }

    /** The later of the two runs is drawn again on top, so it reads as passing over. */
    private fun findCrossing() {
        for (i in 0 until POINTS - 1) for (j in i + 8 until POINTS - 1) {
            if (crosses(i, j)) {
                crossFrom = j - 11
                crossTo = j + 12
                return
            }
        }
    }

    private fun crosses(i: Int, j: Int): Boolean {
        fun side(a: Int, b: Int, c: Int) = (x[b] - x[a]) * (y[c] - y[a]) - (y[b] - y[a]) * (x[c] - x[a])
        return side(i, i + 1, j) * side(i, i + 1, j + 1) <= 0 && side(j, j + 1, i) * side(j, j + 1, i + 1) <= 0
    }

    /**
     * Puts the first [head] points where they are at [progress]: what was just laid still swings,
     * and at the end the whole drawing is pulled up small and swings from the camera.
     */
    fun layOut(s: Stage, progress: Float, head: Float) {
        val small = progress.span(0.72f, 0.9f, easeInOut)
        val since = (progress - 0.86f).coerceAtLeast(0f) * SECONDS
        val swing = (0.15f * sin(since * 2 * PI.toFloat() / 0.24f) * exp(-since / 0.1f) * (1 - progress.span(0.96f, 1f)))
        val c = cos(swing)
        val n = sin(swing)
        val size = mix(1f, SMALL, small)
        val top = mix(TOP, SMALL_TOP, small)
        for (i in 0 until POINTS) {
            var px = x[i] * size
            var py = if (y[i] < TOP) y[i] / TOP * top else top + (y[i] - TOP) * size
            val age = (head - i) / POINTS
            if (age in 0f..0.16f && small == 0f && progress < DRAWN + 0.05f) {
                val loose = sin(age / 0.16f * PI.toFloat()) * 2.5f * (1 - progress.span(DRAWN - 0.06f, DRAWN + 0.04f))
                py += loose
            }
            strand.x[i] = s.px(px * c - py * n)
            strand.y[i] = s.py(px * n + py * c)
        }
    }
}

/** A cord comes out of the camera, draws one line and is pulled small. */
internal fun DrawScope.drawDraw(progress: Float, s: Stage, colors: CordColors) {
    val scene = s.draw
    val strand = scene.strand
    // Steady, easing only into the start and the stop.
    val t = progress.span(0.02f, DRAWN)
    val head = (0.86f * t + 0.14f * t * t * (3 - 2 * t)) * (POINTS - 1)
    if (head <= 0f) return drawHole(s)
    scene.layOut(s, progress, head)
    val gauge = (progress.span(0.72f, 0.9f, easeInOut) * (GAUGES - 1)).toInt()
    val stroke = scene.strokes[gauge]
    drawCord(strand.path(0f, head), colors, stroke, lift = 0f, halo = Color.White)
    if (scene.crossFrom >= 0 && head > scene.crossFrom) drawOver(scene, head, colors, gauge)
    // A closed outline swallows its own end; the loop keeps a loose one.
    if (head < POINTS - 1 || s.shape == null) {
        val hx = strand.at(strand.x, head)
        val hy = strand.at(strand.y, head)
        drawTip(hx, hy, hx - strand.at(strand.x, head - 2f), hy - strand.at(strand.y, head - 2f), stroke.width)
    }
    drawHole(s)
}

/**
 * The passing-over run drawn again: white edge and shade for just the crossing, then the lighter
 * layers a little further each way so that no seam shows where they start.
 */
private fun DrawScope.drawOver(scene: DrawScene, head: Float, colors: CordColors, gauge: Int) {
    val strand = scene.strand
    val from = scene.crossFrom.toFloat()
    val to = minOf(head, scene.crossTo.toFloat())
    val width = scene.strokes[gauge].width
    val edges = scene.bridges[gauge]
    val crossing = strand.path(from, to)
    drawPath(crossing, Color.White, style = edges.halo)
    drawPath(crossing, colors.shade, style = edges.body)
    val longer = strand.path(from - 4f, minOf(head, to + 4f))
    translate(-width * 0.06f, -width * 0.07f) { drawPath(longer, colors.base, style = edges.inner) }
    val longest = strand.path(from - 7f, minOf(head, to + 7f))
    translate(-width * 0.2f, -width * 0.22f) { drawPath(longest, colors.shine, style = edges.shine) }
}

internal class Bridge(width: Float) {
    val halo = Stroke(width * 1.34f, cap = StrokeCap.Butt, join = StrokeJoin.Round)
    val body = Stroke(width, cap = StrokeCap.Butt, join = StrokeJoin.Round)
    val inner = Stroke(width * 0.77f, cap = StrokeCap.Butt, join = StrokeJoin.Round)
    val shine = Stroke(width * 0.16f, cap = StrokeCap.Butt, join = StrokeJoin.Round)
}

private const val SIDE = 120

/**
 * The outline of a symbol's biggest solid part as one smooth closed line, highest point first,
 * x,y pairs within a unit square around 0. Null when that would not look like anything.
 */
fun sampleSymbol(symbol: String?): FloatArray? {
    if (symbol.isNullOrBlank()) return null
    val bitmap = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = SIDE * 0.72f; textAlign = Paint.Align.CENTER }
    Canvas(bitmap).drawText(symbol, SIDE / 2f, SIDE / 2f - (paint.ascent() + paint.descent()) / 2, paint)
    val pixels = IntArray(SIDE * SIDE).also { bitmap.getPixels(it, 0, SIDE, 0, 0, SIDE, SIDE) }
    bitmap.recycle()
    return traceOutline(BooleanArray(SIDE * SIDE) { (pixels[it] ushr 24) > 128 }, SIDE)
}

private fun traceOutline(solid: BooleanArray, side: Int): FloatArray? {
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
            val px = p % side
            val py = p / side
            for (dy in -1..1) for (dx in -1..1) {
                val nx = px + dx
                val ny = py + dy
                if (nx !in 0 until side || ny !in 0 until side) continue
                val q = ny * side + nx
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
    if (bestSize < side * side / 25 || bestSize < total * 0.6f) return null

    fun inside(x: Int, y: Int) = x in 0 until side && y in 0 until side && part[y * side + x] == best
    val start = part.indexOfFirst { it == best }
    val dx = intArrayOf(1, 1, 0, -1, -1, -1, 0, 1)
    val dy = intArrayOf(0, 1, 1, 1, 0, -1, -1, -1)
    var x = start % side
    var y = start / side
    var from = 4
    val xs = ArrayList<Float>()
    val ys = ArrayList<Float>()
    // Walk the edge, always turning as far outwards as there is still shape.
    var firstMove = -1
    for (step in 0 until side * side) {
        var move = -1
        for (turn in 1..8) {
            val d = (from + turn) % 8
            if (inside(x + dx[d], y + dy[d])) {
                move = d
                break
            }
        }
        if (move < 0) return null
        if (x == start % side && y == start / side) {
            if (firstMove < 0) firstMove = move else if (move == firstMove) break
        }
        xs += x.toFloat()
        ys += y.toFloat()
        x += dx[move]
        y += dy[move]
        from = (move + 4) % 8
    }
    val n = xs.size
    if (n < 40) return null

    // Even out the pixel steps, then keep an even run of points.
    val reach = (n / 60).coerceIn(3, 7)
    val sx = FloatArray(n)
    val sy = FloatArray(n)
    for (i in 0 until n) {
        var wx = 0f
        var wy = 0f
        var w = 0f
        for (k in -reach..reach) {
            val g = exp(-(k * k) / (reach * reach * 0.5f))
            val j = ((i + k) % n + n) % n
            wx += xs[j] * g
            wy += ys[j] * g
            w += g
        }
        sx[i] = wx / w
        sy[i] = wy / w
    }
    var perimeter = 0f
    var top = 0
    for (i in 0 until n) {
        val j = (i + 1) % n
        perimeter += hypot(sx[j] - sx[i], sy[j] - sy[i])
        if (sy[i] < sy[top]) top = i
    }
    // A line this long for the area it holds is a scribble at any size.
    if (perimeter * perimeter > bestSize * 90f) return null
    val keep = 150
    return FloatArray(keep * 2) { i ->
        val j = (top + (i / 2) * n / keep) % n
        ((if (i % 2 == 0) sx[j] else sy[j]) - side / 2f) / side
    }
}
