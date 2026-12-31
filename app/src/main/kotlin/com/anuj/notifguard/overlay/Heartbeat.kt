package com.anuj.notifguard.overlay

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import com.anuj.notifguard.ui.components.glow
import com.anuj.notifguard.ui.theme.AuraColors
import kotlin.math.PI
import kotlin.math.sin

/** One lub-dub as (x, height) pairs around the beat's centre; positive is up. */
private val BEAT = floatArrayOf(
    -44f, 0f, -36f, 5f, -30f, 7f, -24f, 4f, -18f, 0f, -12f, 0f, -8f, -9f, 0f, 46f, 8f, -30f, 13f, 4f, 16f, 0f,
    24f, 0f, 30f, 9f, 36f, 13f, 42f, 8f, 48f, 0f,
)

private class Trace(p: LightPaint, trail: Float) {
    val trail = trail
    /** Drawn with the head at x = 0: bright there, gone [trail] pixels behind. */
    fun brush(color: Color) = Brush.horizontalGradient(
        0f to color.copy(alpha = 0f), 0.45f to color.copy(alpha = 0.2f), 0.8f to color.copy(alpha = 0.6f), 1f to color,
        startX = -trail, endX = 0f,
    )
    val wide = brush(p.edge)
    val mid = brush(p.rich)
    val core = brush(p.pale)
    val path = Path()
    val strokes = HashMap<Float, Stroke>()
    fun stroke(width: Float) = strokes.getOrPut(width) { Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round) }
}

private val traces = HashMap<LightPaint, Trace>()

/** A pulse line crosses the top edge, spikes twice, then draws itself into the orb. */
fun DrawScope.drawHeartbeat(progress: Float, time: Float, stage: Stage, colors: AuraColors) {
    val s = stage
    val d = s.dp
    val p = lightPaint(colors)
    val tr = traces[p]?.takeIf { it.trail == s.width * 0.85f } ?: Trace(p, s.width * 0.85f).also { traces[p] = it }

    drawDusk(s, p, progress.span(0f, 0.18f) * (1f - progress.span(0.82f, 1f)))
    drawHoleLight(s, p, progress.span(0f, 0.08f) * (1f - progress.span(0.14f, 0.3f)))

    val base = s.statusBar + 42 * d
    val first = s.width * 0.3f
    val second = s.width * 0.68f
    val head = progress.span(0.03f, 0.66f, HeadEase) * (s.width + 30 * d)
    val collapse = progress.span(0.64f, 0.84f, easeInOut)
    val alive = 1f - progress.span(0.8f, 0.88f)

    // Each beat lights the whole edge for a moment.
    fun thump(at: Float): Float {
        val since = (head - at) / (s.width * 0.42f)
        return if (since < 0f || since > 1f) 0f else (1 - since) * (1 - since)
    }
    val t1 = thump(first)
    val t2 = thump(second)
    val thump = maxOf(t1, t2) * (1 - collapse)
    if (thump > 0f) {
        glow(p.glowEdge, s.holeX, 0f, s.width * 0.75f, (70 + 70 * thump) * d, 0.75f * thump)
        for (i in 0..1) {
            val t = if (i == 0) t1 else t2
            val x = if (i == 0) first else second
            glow(p.glowRich, x, base - 20 * d, 74 * d, 92 * d, t * (1 - collapse))
        }
    }

    fun y(h: Float, at: Float) = base - h * d * (if (at < s.width / 2) 0.95f else 1.2f) * (1 - collapse)
    fun x(at: Float) = s.orbX + (at - s.orbX) * (1 - 0.97f * collapse)

    if (head > 0f && alive > 0f) {
        val path = tr.path
        path.rewind()
        var started = false
        var tipY = base
        var lastX = 0f
        var lastY = base
        fun point(at: Float, h: Float) {
            if (at > head) {
                if (lastX < head && at > lastX) {
                    tipY = lastY + (y(h, at) - lastY) * (head - lastX) / (at - lastX)
                    path.lineTo(0f, tipY)
                    lastX = at
                }
                return
            }
            val px = x(at) - x(head)
            if (!started) path.moveTo(px, y(h, at)) else path.lineTo(px, y(h, at))
            started = true
            lastX = at
            lastY = y(h, at)
            tipY = lastY
        }
        point(-20 * d, 0f)
        for (beat in 0..1) {
            val centre = if (beat == 0) first else second
            for (i in BEAT.indices step 2) point(centre + BEAT[i] * d * 1.15f, BEAT[i + 1])
        }
        point(s.width + 40 * d, 0f)

        val tipX = x(head)
        translate(tipX, 0f) {
            val boost = 1f + 0.6f * collapse
            drawLayer(tr, tr.wide, 30 * d, 0.06f * alive * boost)
            drawLayer(tr, tr.wide, 18 * d, 0.12f * alive * boost)
            drawLayer(tr, tr.wide, 9 * d, 0.3f * alive * boost)
            drawLayer(tr, tr.mid, 4.6f * d, 0.8f * alive)
            drawLayer(tr, tr.core, 2.1f * d, alive)
        }
        val flicker = 0.85f + 0.15f * sin(time * 30f)
        glow(p.glowEdge, tipX, tipY, 34 * d, alpha = 0.8f * alive)
        glow(p.glowPale, tipX, tipY, 11 * d * flicker, alpha = alive)
        glow(p.glowPale, tipX, tipY, 30 * d, 1.3f * d, 0.8f * alive)
        drawCircle(Color.White, 2.4f * d, Offset(tipX, tipY), alive)
    }

    val gather = sin(progress.span(0.7f, 0.92f) * PI.toFloat())
    if (gather > 0f) {
        val cy = base + (s.orbY - base) * collapse
        glow(p.glowPale, s.orbX, cy, mix(120f, 24f, collapse) * d, 2.5f * d, gather)
        glow(p.glowRich, s.orbX, cy, 46 * d, alpha = gather)
    }
    condenseBurst(s, p, progress.span(0.8f, 0.98f))
    condenseBurst(s, p, progress.span(0.88f, 1f))
    drawRestingOrb(s, p, colors, time, progress.span(0.74f, 0.96f))
}

private val HeadEase = CubicBezierEasing(0.3f, 0.1f, 0.6f, 0.95f)

private fun DrawScope.drawLayer(tr: Trace, brush: Brush, width: Float, alpha: Float) {
    drawPath(tr.path, brush, alpha = alpha.coerceAtMost(1f), style = tr.stroke(width), blendMode = BlendMode.Plus)
}
