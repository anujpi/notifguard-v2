package com.anuj.notifguard.overlay

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.withTransform
import com.anuj.notifguard.ui.components.glow
import com.anuj.notifguard.ui.theme.AuraColors
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

private const val N = 220
private val HeadEase = CubicBezierEasing(0.34f, 0.12f, 0.5f, 0.92f)

/** One silk ribbon's spine per side, sampled once per stage, plus scratch space for drawing. */
internal class Ribbons(s: Stage) {
    val x = Array(2) { FloatArray(N) }
    val y = Array(2) { FloatArray(N) }
    val at = FloatArray(N)
    /** Arc length where the run ends and the heart's own outline begins. */
    var heartStart = 0f
    var length = 0f
    val heartCentreY = s.holeY + 138 * s.dp

    private val path = Path()
    private val px = FloatArray(N)
    private val py = FloatArray(N)
    private val nx = FloatArray(N)
    private val ny = FloatArray(N)
    private val w = FloatArray(N)

    init {
        val d = s.dp
        val cx = s.holeX
        val hy = s.holeY
        val far = s.width / 2
        val notch = hy + 104 * d
        val h = 122 * d
        // x offsets are mirrored for the left side.
        val run = floatArrayOf(
            0f, hy,
            0.3f * far, hy - 6 * d, 0.66f * far, hy - 4 * d, 0.8f * far, hy + 36 * d,
            0.98f * far, hy + 86 * d, 0.82f * far, hy + 160 * d, 0.56f * far, hy + 118 * d,
            0.36f * far, hy + 86 * d, 0.2f * far, notch - 62 * d, 0f, notch,
        )
        val heart = floatArrayOf(
            0f, notch,
            0.14f * h, notch - 0.36f * h, 0.62f * h, notch - 0.28f * h, 0.54f * h, notch + 0.14f * h,
            0.49f * h, notch + 0.43f * h, 0.14f * h, notch + 0.6f * h, 0f, notch + 0.8f * h,
        )
        val curves = (run.size - 2) / 6 + (heart.size - 2) / 6
        val runCurves = (run.size - 2) / 6
        for (side in 0..1) {
            val sign = if (side == 0) -1f else 1f
            var total = 0f
            for (i in 0 until N) {
                val u = i * curves / (N - 1f)
                val k = u.toInt().coerceAtMost(curves - 1)
                val t = u - k
                val src = if (k < runCurves) run else heart
                val o = (if (k < runCurves) k else k - runCurves) * 6
                val a = (1 - t).pow(3)
                val b = 3 * (1 - t).pow(2) * t
                val c = 3 * (1 - t) * t * t
                val e = t * t * t
                x[side][i] = cx + sign * (a * src[o] + b * src[o + 2] + c * src[o + 4] + e * src[o + 6])
                y[side][i] = a * src[o + 1] + b * src[o + 3] + c * src[o + 5] + e * src[o + 7]
                if (i > 0) total += hypot(x[side][i] - x[side][i - 1], y[side][i] - y[side][i - 1])
                if (side == 0) {
                    at[i] = total
                    if (u <= runCurves) heartStart = total
                }
            }
            length = total
        }
    }

    /**
     * Lays out one silk strand between arc lengths [tail] and [head]: a sine wave around the spine
     * whose width swells and thins. Returns the number of points.
     */
    fun shape(side: Int, tail: Float, head: Float, d: Float, time: Float, strand: Int, amp: Float, width: Float): Int {
        var n = 0
        val span = (head - tail).coerceAtLeast(1f)
        for (i in 0 until N) {
            if (at[i] < tail || at[i] > head) continue
            val j = (i + 1).coerceAtMost(N - 1)
            val k = (i - 1).coerceAtLeast(0)
            var tx = x[side][j] - x[side][k]
            var ty = y[side][j] - y[side][k]
            val len = hypot(tx, ty).coerceAtLeast(0.001f)
            tx /= len
            ty /= len
            val local = (at[i] - tail) / span
            // The wave calms down on the heart so its shape reads cleanly.
            val calm = 1f - 0.82f * ((at[i] - heartStart + 60 * d) / (90 * d)).coerceIn(0f, 1f)
            val wave = sin(at[i] / (34 * d) - time * 5f + strand * 2.1f + side) * amp * calm * sin(local * PI.toFloat())
            nx[n] = -ty
            ny[n] = tx
            px[n] = x[side][i] - ty * wave
            py[n] = y[side][i] + tx * wave
            val body = sin(local.pow(0.8f) * PI.toFloat() * 0.94f).coerceAtLeast(0f).pow(0.6f)
            val twist = 0.55f + 0.45f * sin(at[i] / (46 * d) + time * 3f + strand * 1.3f + side * 2f)
            w[n] = width * body * twist
            n++
        }
        return n
    }

    fun outline(n: Int, scale: Float): Path {
        path.rewind()
        if (n < 2) return path
        for (i in 0 until n) {
            val ox = px[i] + nx[i] * w[i] * scale
            val oy = py[i] + ny[i] * w[i] * scale
            if (i == 0) path.moveTo(ox, oy) else path.lineTo(ox, oy)
        }
        for (i in n - 1 downTo 0) path.lineTo(px[i] - nx[i] * w[i] * scale, py[i] - ny[i] * w[i] * scale)
        path.close()
        return path
    }

    private val edgeX = FloatArray(N)
    private val edgeY = FloatArray(N)

    /** Remembers the strand just laid out as one side of the veil. */
    fun holdEdge(n: Int) {
        px.copyInto(edgeX, 0, 0, n)
        py.copyInto(edgeY, 0, 0, n)
    }

    /** The translucent sheet between the held strand and the one laid out now. */
    fun veil(n: Int): Path {
        path.rewind()
        if (n < 2) return path
        for (i in 0 until n) if (i == 0) path.moveTo(px[i], py[i]) else path.lineTo(px[i], py[i])
        for (i in n - 1 downTo 0) path.lineTo(edgeX[i], edgeY[i])
        path.close()
        return path
    }

    fun spine(n: Int): Path {
        path.rewind()
        for (i in 0 until n) if (i == 0) path.moveTo(px[i], py[i]) else path.lineTo(px[i], py[i])
        return path
    }

    /** Index into the spine nearest to arc length [s]. */
    fun index(s: Float): Int {
        var lo = 0
        var hi = N - 1
        while (lo < hi) {
            val mid = (lo + hi) / 2
            if (at[mid] < s) lo = mid + 1 else hi = mid
        }
        return lo
    }
}

private val strokes = HashMap<Float, Stroke>()
private fun hair(width: Float) = strokes.getOrPut(width) { Stroke(width, cap = StrokeCap.Round) }

/**
 * Light seeps from the camera along the top edge, two silk ribbons run out, fold back, meet in a
 * heart and condense into the orb. [progress] 0..1 is the sequence; [time] keeps the silk alive.
 */
fun DrawScope.drawAfterglow(progress: Float, time: Float, stage: Stage, colors: AuraColors) {
    val s = stage
    val d = s.dp
    val p = lightPaint(colors)
    val ribbons = s.ribbons

    val condense = progress.span(0.76f, 0.92f, easeInOut)
    val alive = 1f - progress.span(0.84f, 0.93f)
    drawDusk(s, p, progress.span(0f, 0.2f) * (1f - progress.span(0.82f, 1f)))

    val seep = progress.span(0f, 0.26f, easeOut)
    val drain = 1f - progress.span(0.18f, 0.5f)
    if (drain > 0f && seep > 0f) {
        val reach = mix(s.holeRadius * 2, s.width * 0.62f, seep)
        glow(p.glowEdge, s.holeX, s.holeY, reach, mix(14f, 40f, seep) * d, 0.85f * drain)
        glow(p.glowRich, s.holeX, s.holeY, reach * 0.8f, 12 * d, 0.8f * drain)
        glow(p.glowPale, s.holeX, s.holeY, reach * 0.55f, 3.5f * d, drain)
    }
    drawHoleLight(s, p, progress.span(0f, 0.08f) * (1f - progress.span(0.25f, 0.45f)))

    val head = progress.span(0.06f, 0.67f, HeadEase) * ribbons.length
    if (head > 0f && alive > 0f) {
        val trailing = (head - ribbons.length * 0.46f).coerceAtLeast(0f)
        val tail = mix(trailing, ribbons.heartStart, progress.span(0.46f, 0.72f, easeInOut))
        // The finished heart swells once, then shrinks up into the orb.
        val swell = sin(progress.span(0.66f, 0.79f) * PI.toFloat())
        val scale = (1f + 0.09f * swell) * (1f - 0.86f * condense)
        val cy = mix(ribbons.heartCentreY, s.orbY, condense)
        withTransform({
            translate(0f, cy - ribbons.heartCentreY)
            scale(scale, scale, Offset(s.holeX, ribbons.heartCentreY))
        }) {
            val gathered = progress.span(0.62f, 0.72f)
            if (gathered > 0f) {
                glow(p.glowEdge, s.holeX, ribbons.heartCentreY, 96 * d, 88 * d, (0.3f + 0.35f * swell) * gathered * alive)
            }
            for (side in 0..1) drawRibbon(s, p, side, tail, head, time, alive)
        }
        val flare = sin(progress.span(0.6f, 0.74f) * PI.toFloat())
        if (flare > 0f) {
            val tip = ribbons.y[0][N - 1]
            glow(p.glowPale, s.holeX, tip, 26 * d, alpha = flare)
            glow(p.glowPale, s.holeX, tip, 80 * d, 1.6f * d, flare)
        }
    }

    // Embers shed where the ribbons have just passed.
    if (progress in 0.1f..0.9f) for (i in 0 until 26) {
        val born = 0.1f + (i * 0.618f % 1f) * 0.62f
        val age = (progress - born) / 0.24f
        if (age !in 0f..1f) continue
        val k = ribbons.index(born.span(0.06f, 0.67f, HeadEase) * ribbons.length)
        val side = i % 2
        val drift = (i * 0.3819f % 1f - 0.5f) * 44 * d
        val ex = ribbons.x[side][k] + drift * age
        val ey = ribbons.y[side][k] + (10 + 34 * (i * 0.7548f % 1f)) * d * age
        val twinkle = 0.6f + 0.4f * sin(time * 14f + i)
        glow(p.glowPale, ex, ey, (2f + 3f * (i % 3)) * d * (1 - age * 0.5f), alpha = (1 - age) * twinkle)
    }

    condenseBurst(s, p, progress.span(0.86f, 1f))
    drawRestingOrb(s, p, colors, time, progress.span(0.82f, 0.99f))
}

private fun DrawScope.drawRibbon(s: Stage, p: LightPaint, side: Int, tail: Float, head: Float, time: Float, alpha: Float) {
    val d = s.dp
    val ribbons = s.ribbons
    // Soft aura around the silk, stamped along the spine.
    var at = tail
    val step = 13 * d
    while (at < head) {
        val local = (at - tail) / (head - tail).coerceAtLeast(1f)
        val k = ribbons.index(at)
        glow(p.glowEdge, ribbons.x[side][k], ribbons.y[side][k], (13 + 17 * local) * d, alpha = 0.13f * alpha)
        at += step
    }
    for (strand in 0..2) {
        val n = ribbons.shape(side, tail, head, d, time, strand, 13 * d, (10f - 2.4f * strand) * d)
        if (strand == 0) ribbons.holdEdge(n)
        if (strand == 2) drawPath(ribbons.veil(n), p.rich, alpha = 0.2f * alpha, blendMode = BlendMode.Plus)
        val tone = if (strand == 1) p.rich else p.edge
        drawPath(ribbons.outline(n, 2.1f), tone, alpha = 0.09f * alpha, blendMode = BlendMode.Plus)
        drawPath(ribbons.outline(n, 1f), tone, alpha = 0.3f * alpha, blendMode = BlendMode.Plus)
        drawPath(ribbons.outline(n, 0.4f), if (strand == 1) p.core else p.rich, alpha = 0.4f * alpha, blendMode = BlendMode.Plus)
        drawPath(ribbons.spine(n), if (strand == 0) p.pale else p.core, alpha = (if (strand == 0) 0.85f else 0.45f) * alpha, style = hair(1.3f * d), blendMode = BlendMode.Plus)
    }
    if (head < ribbons.length - 1f) {
        val k = ribbons.index(head)
        val hx = ribbons.x[side][k]
        val hy = ribbons.y[side][k]
        glow(p.glowRich, hx, hy, 24 * d, alpha = 0.9f * alpha)
        glow(p.glowPale, hx, hy, 9 * d, alpha = alpha)
    }
}

/** The ring of light thrown off as something collapses into the orb. */
internal fun DrawScope.condenseBurst(s: Stage, p: LightPaint, t: Float) {
    if (t <= 0f || t >= 1f) return
    val at = Offset(s.orbX, s.orbY)
    val r = s.orbRadius * mix(1f, 4.4f, easeOut.transform(t))
    drawCircle(p.core, r, at, 0.1f * (1 - t), style = hair(9 * s.dp), blendMode = BlendMode.Plus)
    drawCircle(p.core, r, at, 0.65f * (1 - t), style = hair(1.3f * s.dp), blendMode = BlendMode.Plus)
    glow(p.glowPale, s.orbX, s.orbY, s.orbRadius * 3, alpha = 0.8f * (1 - t))
}
