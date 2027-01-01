package com.anuj.notifguard.overlay

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.theme.CordColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

private const val SECONDS = 1.5f
private const val POINTS = 90
private const val WIDTH = 9f

/** How far below the camera the tight cord meets the right edge, at most. */
private const val DROP = 72f

/** When the far end gets there, is let go, and when the cord is home. */
private const val STRUNG = 0.14f
private const val LET_GO = 0.72f
private const val HOME = 0.9f

/** What is left hanging out of the camera. */
private const val END = 50f

internal class PluckScene(s: Stage) {
    val strand = Strand(POINTS)
    val stroke = CordStroke(WIDTH * s.dp)
    /** The far end, in dp from the camera: on the screen's right edge. */
    val farX = s.width / (2 * s.dp) + 6f
    val farY = minOf(DROP, farX * 0.37f)
}

/** A cord shot to the right edge, plucked twice with both ends held, then let go. */
internal fun DrawScope.drawPluck(progress: Float, s: Stage, colors: CordColors) {
    val scene = s.pluck
    val strand = scene.strand
    val length = hypot(scene.farX, scene.farY)
    val straight = atan2(scene.farY, scene.farX)
    if (progress <= 0f) return drawHole(s)
    var loose = false
    if (progress < LET_GO) {
        // Shooting out with a belly in it, which is then pulled out tight.
        val out = progress.span(0f, STRUNG, easeInOut)
        val tight = (progress - STRUNG) * SECONDS
        val slack = if (tight < 0f) 22f * (1 - out) + 5f else 5f * exp(-tight / 0.03f) * cos(tight * 60f)
        val wave = standing(progress, 0.18f, 0.27f, 34f) + standing(progress, 0.43f, 0.52f, -29f)
        val reach = if (progress < STRUNG) out else 1f
        val nx = -sin(straight)
        val ny = cos(straight)
        for (i in 0 until POINTS) {
            val u = i / (POINTS - 1f)
            val arch = sin(u * PI.toFloat())
            // The belly hangs straight down; the wave swings square to the cord.
            val x = scene.farX * u * reach + nx * wave * arch
            val y = scene.farY * u * reach + ny * wave * arch + slack * 4 * u * (1 - u)
            strand.x[i] = s.px(x)
            strand.y[i] = s.py(y)
        }
        loose = progress < STRUNG
    } else {
        // Reeled home with a wave running down to the free end, which is the whip.
        val reel = progress.span(LET_GO, HOME)
        val left = mix(length, END, 1 - (1 - reel).pow(2.2f))
        val turn = reel.span(0f, 0.85f, easeInOut)
        val since = (progress - HOME + 0.04f).coerceAtLeast(0f) * SECONDS
        val swing = 0.42f * sin(since * 2 * PI.toFloat() / 0.28f) * exp(-since / 0.13f) * (1 - progress.span(0.96f, 1f))
        val root = mix(straight, PI.toFloat() / 2, turn) + swing
        val lag = 0.5f * sin(reel * PI.toFloat()) + swing * 0.8f
        val whip = 0.9f * sin(reel * PI.toFloat())
        // The little set the cord keeps once it hangs: out a touch, and back under.
        val set = 0.34f * reel
        val step = left / (POINTS - 1)
        var x = 0f
        var y = 0f
        for (i in 0 until POINTS) {
            strand.x[i] = s.px(x)
            strand.y[i] = s.py(y)
            val u = i / (POINTS - 1f)
            val a = root - lag * u * u + whip * sin((u * 1.3f - reel) * 2 * PI.toFloat()) + set * sin(u * 2 * PI.toFloat())
            x += cos(a) * step
            y += sin(a) * step
        }
        loose = true
    }
    val w = scene.stroke.width
    drawCord(strand.path(smooth = false), colors, scene.stroke, lift = 0f, halo = Color.White)
    val last = POINTS - 1
    if (loose) drawTip(strand.x[last], strand.y[last], strand.x[last] - strand.x[last - 3], strand.y[last] - strand.y[last - 3], w)
    drawHole(s)
}

/** How far the middle of the tight cord is aside: drawn there by [at], let go, ringing and dying. */
private fun standing(progress: Float, from: Float, at: Float, depth: Float): Float {
    if (progress <= from) return 0f
    if (progress <= at) return depth * progress.span(from, at, easeOut)
    val t = (progress - at) * SECONDS
    return depth * cos(t * 2 * PI.toFloat() / 0.095f) * exp(-t / 0.2f) * (1 - abs(progress - at).span(0.2f, 0.26f))
}
