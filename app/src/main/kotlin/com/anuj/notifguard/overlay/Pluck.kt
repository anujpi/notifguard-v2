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
import kotlin.math.sqrt

private const val SECONDS = 1.5f
private const val POINTS = 97
private const val WIDTH = 9f
private const val GAUGE_REST = 7.5f

/** How far below the camera the tight cord lies. */
private const val LINE = 46f

private const val FIRST = 0.27f
private const val SECOND = 0.52f

/** Where it comes to rest: hung over the camera, with one end longer than the other. In dp. */
private const val REST_SPREAD = 15f
private const val REST_SHORT = 40f
private const val REST_LONG = 62f

internal class PluckScene(s: Stage) {
    val strand = Strand(POINTS)
    val stroke = CordStroke(WIDTH * s.dp)
    val thin = CordStroke(GAUGE_REST * s.dp)
    /** Past both edges, so the ends are out of sight while it is strung. */
    val far = s.width / (2 * s.dp) + 24f
}

/** A cord pulled tight across the top, plucked twice, then hung over the camera. */
internal fun DrawScope.drawPluck(progress: Float, s: Stage, colors: CordColors) {
    val scene = s.pluck
    val strand = scene.strand
    val far = scene.far

    // Strung: the slack snaps out and quivers once.
    val pull = progress.span(0f, 0.15f, easeIn)
    val quiver = (progress - 0.15f) * SECONDS
    val slack = if (progress < 0.15f) 92f * (1 - pull) else -7f * exp(-quiver / 0.07f) * sin(quiver * 38f)

    // Caught in the middle by the camera; the ends come in from both edges and swing to a stop.
    val gather = progress.span(0.72f, 0.92f, easeInOut)
    val since = (progress - 0.86f).coerceAtLeast(0f) * SECONDS
    val swing = gather * 9f * sin(since * 26f) * exp(-since / 0.1f) * (1 - progress.span(0.95f, 1f))

    for (i in 0 until POINTS) {
        val u = i * 2f / (POINTS - 1) - 1f
        val along = u * far
        val hang = 1 - u * u
        val flat = LINE + slack * hang + pluck(along, progress, FIRST, 52f) + pluck(along, progress, SECOND, -40f)
        val reach = abs(u)
        // Round over the top, then straight down.
        val restX = REST_SPREAD * u / sqrt(u * u + 0.05f) + swing * reach * reach
        val restY = (if (u < 0) REST_SHORT else REST_LONG) * (sqrt(reach * reach + 0.02f) - 0.14f)
        val x = mix(along, restX, gather)
        val y = mix(flat, restY, gather)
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
