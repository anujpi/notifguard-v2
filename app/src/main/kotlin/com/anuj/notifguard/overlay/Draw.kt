package com.anuj.notifguard.overlay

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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

private const val SECONDS = 2.2f
private const val POINTS = 420
private const val DRAWN = 0.68f

/** Where the drawing starts under the camera and how big it is drawn. */
private const val TOP = 34f
private const val TALL = 150f
private const val HALF_WIDE = 96f
/** And once pulled small: all of it inside the window that stays behind. */
private const val SMALL_TOP = 18f
private const val SMALL_TALL = 50f
private const val SMALL_HALF_WIDE = 45f

private const val WIDTH = 8.5f
private const val SMALL_WIDTH = 4.6f
private const val GAUGES = 12

/** A loose overhand loop: down from the camera, once round, across itself and away. x, y in dp. */
private val LOOP = floatArrayOf(
    0f, 0f, 0f, 22f, 3f, 46f, 14f, 72f, 36f, 98f, 55f, 122f, 55f, 148f, 36f, 167f, 6f, 173f,
    -28f, 167f, -50f, 149f, -53f, 125f, -38f, 106f, -10f, 96f, 22f, 97f, 50f, 106f, 70f, 123f, 80f, 148f, 80f, 170f,
)
private const val LOOP_SMALL = 0.33f
private const val LOOP_SMALL_TOP = 22f

/**
 * The line the cord takes, worked out once: in dp from the camera, the neck down from it first,
 * then the drawing under [TOP].
 */
internal class DrawScene(s: Stage) {
    val strand = Strand(POINTS)
    private val x = FloatArray(POINTS)
    private val y = FloatArray(POINTS)
    /** Points before this are the neck; the loop has none apart from itself. */
    private var neck = 0
    private var joinY = TOP
    /** What the drawing shrinks to, and where its top then is. */
    private var smallSize = LOOP_SMALL
    private var smallTop = LOOP_SMALL_TOP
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
            resample(spline(LOOP), 0, POINTS)
            findCrossing()
        } else {
            hang(shape)
        }
    }

    /** [shape] starts where the neck joins it; that point is put straight under the camera. */
    private fun hang(shape: FloatArray) {
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var half = 0f
        for (i in 0 until shape.size / 2) {
            minY = minOf(minY, shape[2 * i + 1])
            maxY = maxOf(maxY, shape[2 * i + 1])
            half = maxOf(half, abs(shape[2 * i] - shape[0]))
        }
        val tall = (maxY - minY).coerceAtLeast(0.001f)
        val scale = minOf(TALL / tall, HALF_WIDE / half)
        smallSize = minOf(SMALL_TALL / tall, SMALL_HALF_WIDE / half) / scale
        smallTop = SMALL_TOP
        joinY = TOP + (shape[1] - minY) * scale
        val line = FloatArray(shape.size) {
            if (it % 2 == 0) (shape[it] - shape[0]) * scale else TOP + (shape[it] - minY) * scale
        }
        var length = 0f
        for (i in 1 until line.size / 2) length += hypot(line[2 * i] - line[2 * i - 2], line[2 * i + 1] - line[2 * i - 1])
        neck = (POINTS * joinY / (joinY + length)).toInt().coerceIn(2, POINTS / 3)
        for (i in 0 until neck) y[i] = joinY * i / neck
        resample(line, neck, POINTS - neck)
    }

    /** Spreads [count] points evenly along [line], from index [at]. */
    private fun resample(line: FloatArray, at: Int, count: Int) {
        val n = line.size / 2
        val length = FloatArray(n)
        for (i in 1 until n) length[i] = length[i - 1] + hypot(line[2 * i] - line[2 * i - 2], line[2 * i + 1] - line[2 * i - 1])
        var k = 0
        for (i in 0 until count) {
            val along = length[n - 1] * i / (count - 1)
            while (k < n - 2 && length[k + 1] < along) k++
            val t = ((along - length[k]) / (length[k + 1] - length[k]).coerceAtLeast(0.001f)).coerceIn(0f, 1f)
            x[at + i] = mix(line[2 * k], line[2 * k + 2], t)
            y[at + i] = mix(line[2 * k + 1], line[2 * k + 3], t)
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
     * How far the steel end stands out of the cord, 0..1. It draws in round a sharp corner and over line already laid,
     * where it would lie across the cord like something dropped there.
     */
    fun tipOut(head: Float, width: Float): Float {
        val hx = strand.at(strand.x, head)
        val hy = strand.at(strand.y, head)
        var i = head.toInt()
        var px = hx
        var py = hy
        var long = 0f
        while (i > 0 && long < width * 1.8f) {
            long += hypot(px - strand.x[i], py - strand.y[i])
            px = strand.x[i]
            py = strand.y[i]
            i--
        }
        val straight = if (long > 0f) hypot(hx - px, hy - py) / long else 1f
        // Past the line it has just come along, whatever is near is line it is crossing or closing on.
        while (i > 0 && long < width * 4f) {
            long += hypot(strand.x[i + 1] - strand.x[i], strand.y[i + 1] - strand.y[i])
            i--
        }
        var near = Float.MAX_VALUE
        while (i >= 0) {
            near = minOf(near, hypot(hx - strand.x[i], hy - strand.y[i]))
            i--
        }
        return straight.span(0.86f, 0.97f) * (near / width).span(1.3f, 2.2f)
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
        val size = mix(1f, smallSize, small)
        val top = mix(TOP, smallTop, small)
        val join = top + (joinY - TOP) * size
        for (i in 0 until POINTS) {
            var px = x[i] * size
            var py = when {
                i < neck -> y[i] / joinY * join
                y[i] < TOP -> y[i] / TOP * top
                else -> top + (y[i] - TOP) * size
            }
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
    drawCord(strand.path(0f, head, smooth = false), colors, stroke, lift = 0f, halo = Color.White)
    if (scene.crossFrom >= 0 && head > scene.crossFrom) drawOver(scene, head, colors, gauge)
    // A closed outline swallows its own end; the loop keeps a loose one.
    if (head < POINTS - 1 || s.shape == null) {
        val hx = strand.at(strand.x, head)
        val hy = strand.at(strand.y, head)
        // It points along the last cord width of line: the last point alone would leave it hanging under a sharp corner.
        var back = head
        var long = 0f
        while (back > 0f && long < stroke.width) {
            val next = maxOf(back - 1f, 0f)
            long += hypot(strand.at(strand.x, back) - strand.at(strand.x, next), strand.at(strand.y, back) - strand.at(strand.y, next))
            back = next
        }
        drawTip(hx, hy, hx - strand.at(strand.x, back), hy - strand.at(strand.y, back), stroke.width, scene.tipOut(head, stroke.width))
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

