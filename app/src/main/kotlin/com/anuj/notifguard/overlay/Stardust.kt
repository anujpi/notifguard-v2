package com.anuj.notifguard.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.anuj.notifguard.ui.components.glow
import com.anuj.notifguard.ui.theme.AuraColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val COUNT = 130

/** Where every mote starts, how it swirls and where it lands. Seeded, so each arrival looks the same. */
internal class Dust(s: Stage) {
    val from = FloatArray(COUNT * 2)
    val bend = FloatArray(COUNT * 2)
    val to = FloatArray(COUNT * 2)
    val delay = FloatArray(COUNT)
    val size = FloatArray(COUNT)
    val phase = FloatArray(COUNT)
    val centreY = s.holeY + 132 * s.dp

    init {
        val r = Random(11)
        val shape = s.shape?.takeIf { it.size >= 2 } ?: heartShape()
        val n = shape.size / 2
        val scale = (if (s.shape == null) 132 else 160) * s.dp
        for (i in 0 until COUNT) {
            val x = 2 * i
            val y = x + 1
            from[x] = s.width * (i + r.nextFloat()) / COUNT
            from[y] = s.holeY - 6 * s.dp + r.nextFloat() * 16 * s.dp
            val k = i * n / COUNT
            to[x] = s.holeX + shape[2 * k] * scale + (r.nextFloat() - 0.5f) * 5 * s.dp
            to[y] = centreY + shape[2 * k + 1] * scale + (r.nextFloat() - 0.5f) * 5 * s.dp
            // Fall outwards first, then swing in.
            bend[x] = from[x] + (from[x] - s.holeX) * 0.22f + (r.nextFloat() - 0.5f) * 90 * s.dp
            bend[y] = s.holeY + (40 + 170 * r.nextFloat()) * s.dp
            delay[i] = r.nextFloat() * 0.22f
            size[i] = (0.9f + 2.1f * r.nextFloat().pow(2.4f)) * s.dp
            phase[i] = r.nextFloat() * 6.28f
        }
    }
}

/** Points filling a heart, unit sized around 0: an evenly spaced outline and a little dust inside. */
private fun heartShape(): FloatArray {
    fun hx(t: Float) = 16 * sin(t).pow(3) / 34f
    fun hy(t: Float) = -(13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t) + 2.5f) / 34f
    val fine = 600
    val step = 2 * PI.toFloat() / fine
    val length = FloatArray(fine + 1)
    for (i in 1..fine) length[i] = length[i - 1] + hypot(hx(i * step) - hx((i - 1) * step), hy(i * step) - hy((i - 1) * step))
    val outline = COUNT * 4 / 5
    val out = FloatArray(COUNT * 2)
    val r = Random(5)
    var k = 0
    for (i in 0 until COUNT) {
        val inner = i >= outline
        val t = if (inner) r.nextFloat() * 6.28f else {
            while (length[k] < length[fine] * i / outline) k++
            k * step
        }
        val fill = if (inner) sqrt(r.nextFloat()) * 0.82f else 1f
        out[2 * i] = hx(t) * fill
        out[2 * i + 1] = hy(t) * fill
    }
    return out
}

/** The symbol's silhouette as points: its outline mostly, plus some of its inside. Null if it can't be drawn. */
fun sampleSymbol(symbol: String?): FloatArray? {
    if (symbol.isNullOrBlank()) return null
    val side = 72
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = side * 0.75f; textAlign = Paint.Align.CENTER }
    Canvas(bitmap).drawText(symbol, side / 2f, side / 2f - (paint.ascent() + paint.descent()) / 2, paint)
    val pixels = IntArray(side * side).also { bitmap.getPixels(it, 0, side, 0, 0, side, side) }
    bitmap.recycle()
    fun solid(x: Int, y: Int) = x in 0 until side && y in 0 until side && (pixels[y * side + x] ushr 24) > 128
    val edge = ArrayList<Int>()
    val inside = ArrayList<Int>()
    for (y in 0 until side) for (x in 0 until side) if (solid(x, y)) {
        val border = !solid(x - 2, y) || !solid(x + 2, y) || !solid(x, y - 2) || !solid(x, y + 2)
        (if (border) edge else inside).add(y * side + x)
    }
    if (edge.size < 24) return null
    val picked = spread(edge, side, COUNT * 4 / 5) + inside.shuffled(Random(3)).take(COUNT / 5)
    return FloatArray(picked.size * 2) { i ->
        val p = picked[i / 2]
        ((if (i % 2 == 0) p % side else p / side) - side / 2f) / side
    }
}

/** Farthest-point sampling: [count] pixels as evenly apart as they can be. */
private fun spread(pixels: List<Int>, side: Int, count: Int): List<Int> {
    val nearest = IntArray(pixels.size) { Int.MAX_VALUE }
    var next = 0
    return List(minOf(count, pixels.size)) {
        val p = pixels[next]
        var far = 0
        for (i in pixels.indices) {
            val dx = pixels[i] % side - p % side
            val dy = pixels[i] / side - p / side
            nearest[i] = minOf(nearest[i], dx * dx + dy * dy)
            if (nearest[i] > nearest[far]) far = i
        }
        next = far
        p
    }
}

/** Motes fall from the top edge, gather into her symbol, shimmer, then pour into the orb. */
fun DrawScope.drawStardust(progress: Float, time: Float, stage: Stage, colors: AuraColors) {
    val s = stage
    val d = s.dp
    val p = lightPaint(colors)
    val dust = s.dust

    drawDusk(s, p, progress.span(0f, 0.2f) * (1f - progress.span(0.84f, 1f)))
    val rim = progress.span(0f, 0.12f, easeOut) * (1f - progress.span(0.14f, 0.42f))
    if (rim > 0f) {
        glow(p.glowEdge, s.holeX, 0f, s.width * 0.8f, 44 * d, rim)
        glow(p.glowPale, s.holeX, s.holeY, s.width * 0.55f, 4 * d, 0.8f * rim)
    }

    val formed = progress.span(0.42f, 0.66f) * (1f - progress.span(0.74f, 0.86f))
    glow(p.glowEdge, s.holeX, dust.centreY, 110 * d, alpha = 0.6f * formed)

    val pour = progress.span(0.74f, 0.9f)
    val gone = 1f - progress.span(0.86f, 0.92f)
    if (gone > 0f) for (i in 0 until COUNT) {
        val delay = dust.delay[i]
        val born = progress.span(delay * 0.6f, delay * 0.6f + 0.06f)
        if (born <= 0f) continue
        val x = 2 * i
        val y = x + 1
        val twinkle = 0.72f + 0.28f * sin(time * (5f + dust.phase[i]) + dust.phase[i] * 7)
        val alpha = born * gone * twinkle
        val bright = i % 9 == 0
        // Two earlier positions make the streak behind each mote.
        for (ghost in 2 downTo 0) {
            val at = progress - ghost * 0.022f
            val t = at.span(0.04f + delay, 0.46f + delay, easeFlow)
            val u = 1 - t
            var px = u * u * dust.from[x] + 2 * u * t * dust.bend[x] + t * t * dust.to[x]
            var py = u * u * dust.from[y] + 2 * u * t * dust.bend[y] + t * t * dust.to[y]
            val wobble = (1.2f + 6f * u) * d
            px += sin(time * 2.3f + dust.phase[i]) * wobble * 0.5f
            py += cos(time * 1.9f + dust.phase[i]) * wobble * 0.5f
            val in_ = easeInOut.transform(at.span(0.74f + delay * 0.25f, 0.86f + delay * 0.25f))
            if (in_ > 0f) {
                // Spiral as it falls into the orb.
                val dx = px - s.orbX
                val dy = py - s.orbY
                val a = in_ * 1.6f
                val keep = 1 - in_
                px = s.orbX + (dx * cos(a) - dy * sin(a)) * keep
                py = s.orbY + (dx * sin(a) + dy * cos(a)) * keep
            }
            val moving = (t < 0.985f && t > 0f) || in_ > 0f
            if (ghost > 0 && !moving) continue
            val fade = if (ghost == 0) 1f else 0.34f / ghost
            // Motes tighten as they arrive so the shape stays legible.
            val settle = 1f - 0.34f * formed
            val r = dust.size[i] * (1f - 0.24f * ghost) * (0.5f + 0.5f * settle)
            glow(if (i % 3 == 0) p.glowRich else p.glowEdge, px, py, r * 5.5f * settle, alpha = alpha * fade * 0.8f * settle)
            drawCircle(if (i % 3 == 0) p.core else p.pale, r * 0.85f, Offset(px, py), alpha * fade, blendMode = BlendMode.Plus)
            if (ghost == 0 && bright) {
                val flare = alpha * (0.4f + 0.6f * sin(time * 3f + dust.phase[i]).coerceAtLeast(0f)) * (1 - pour)
                glow(p.glowPale, px, py, r * 9, 0.9f * d, flare)
                glow(p.glowPale, px, py, 0.9f * d, r * 9, flare)
                drawCircle(Color.White, r * 0.55f, Offset(px, py), alpha)
            }
        }
    }

    // One glint sweeps the finished shape.
    val sweep = progress.span(0.58f, 0.76f)
    if (sweep > 0f && sweep < 1f) {
        val gx = s.holeX + mix(-80f, 80f, sweep) * d
        glow(p.glowPale, gx, dust.centreY, 26 * d, 96 * d, 0.34f * sin(sweep * PI.toFloat()))
    }

    condenseBurst(s, p, progress.span(0.87f, 1f))
    drawRestingOrb(s, p, colors, time, progress.span(0.8f, 0.98f))
}
