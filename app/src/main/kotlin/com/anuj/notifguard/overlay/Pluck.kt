package com.anuj.notifguard.overlay

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.theme.CordColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

private const val SECONDS = 1.5f
private const val POINTS = 97
private const val WIDTH = 9f
private const val GAUGE_REST = 7.5f

/** How far below the camera the tight cord lies. */
private const val LINE = 46f

private const val FIRST = 0.27f
private const val SECOND = 0.52f

/** Where the cord comes to rest: half its span, its ends and its sag, in dp from the camera. */
private const val REST_HALF = 37f
private const val REST_TOP = 31f
private const val REST_SAG = 9f
/** How much lower the right end hangs than the left, so it never reads as a face. */
private const val REST_LEAN = 10f

internal class PluckScene(s: Stage) {
    val strand = Strand(POINTS)
    val stroke = CordStroke(WIDTH * s.dp)
    val thin = CordStroke(GAUGE_REST * s.dp)
    /** Past both edges, so the ends are out of sight while it is strung. */
    val far = s.width / (2 * s.dp) + 24f
}

/** A cord pulled tight across the top, plucked twice, then let go to hang. */
internal fun DrawScope.drawPluck(progress: Float, s: Stage, colors: CordColors) {
    val scene = s.pluck
    val strand = scene.strand
    val far = scene.far

    // Strung: the slack snaps out and quivers once.
    val pull = progress.span(0f, 0.15f, easeIn)
    val quiver = (progress - 0.15f) * SECONDS
    val slack = if (progress < 0.15f) 92f * (1 - pull) else -7f * exp(-quiver / 0.07f) * sin(quiver * 38f)

    val gather = progress.span(0.72f, 0.93f, easeInOut)
    val half = mix(far, REST_HALF, gather)
    val since = (progress - 0.84f).coerceAtLeast(0f) * SECONDS
    // Let go, the middle drops, comes back and settles.
    val drop = if (progress < 0.72f) 0f else gather * REST_SAG + 13f * sin(progress.span(0.74f, 1f) * 3 * PI.toFloat()) * exp(-since / 0.12f) * (1 - progress.span(0.95f, 1f))
    val top = mix(LINE, REST_TOP, gather)

    for (i in 0 until POINTS) {
        val u = i * 2f / (POINTS - 1) - 1f
        val x = u * half
        val hang = 1 - u * u
        // The low point sits off centre towards the lower end.
        val belly = hang * (1 + 0.4f * u * gather)
        var y = top + slack * hang + drop * belly
        // A real piece of cord never hangs quite level.
        y += REST_LEAN * u * gather
        y += pluck(x, progress, FIRST, 52f) + pluck(x, progress, SECOND, -40f)
        strand.x[i] = s.px(x)
        strand.y[i] = s.py(y)
    }
    val stroke = if (gather > 0.6f) scene.thin else scene.stroke
    drawCord(strand.path(), colors, stroke, lift = 0f, halo = Color.White)
    if (gather > 0f) {
        val w = stroke.width
        drawTip(strand.x[0], strand.y[0], strand.x[0] - strand.x[3], strand.y[0] - strand.y[3], w)
        drawTip(strand.x[POINTS - 1], strand.y[POINTS - 1], strand.x[POINTS - 1] - strand.x[POINTS - 4], strand.y[POINTS - 1] - strand.y[POINTS - 4], w)
    }
    drawHole(s)
}

/**
 * The cord's height at [x] from one pluck released at [at]: drawn aside to a point, then two
 * kinks running out to the edges while the middle rings and dies.
 */
private fun pluck(x: Float, progress: Float, at: Float, depth: Float): Float {
    val held = progress.span(at - 0.1f, at - 0.015f, easeOut)
    if (held <= 0f) return 0f
    // Sharp where it is held, rounder once it is running.
    fun point(u: Float, sharp: Float = 1.35f) = exp(-(abs(u) / 44f).pow(sharp))
    if (progress <= at) return depth * held * point(x)
    val t = (progress - at) * SECONDS
    val run = 760f * t
    // Each half keeps most of its height as it goes, so it is still there to see at the edge.
    val out = 0.72f * exp(-t / 0.45f) * (point(x - run, 1.8f) + point(x + run, 1.8f))
    val ring = -0.62f * exp(-(x / 58f).pow(2)) * cos(t * 2 * PI.toFloat() / 0.13f - 2.2f) * exp(-t / 0.09f)
    val blend = (t / 0.035f).coerceAtMost(1f)
    return depth * mix(point(x), out + ring * blend, blend)
}
