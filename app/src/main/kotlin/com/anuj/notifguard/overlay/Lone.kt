package com.anuj.notifguard.overlay

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.components.drawFace
import com.anuj.notifguard.ui.theme.CordColors
import kotlin.math.PI
import kotlin.math.sin

/*
 * The marble, the cat and the sloth for a private person: by the camera, with no plate, and no letter or symbol that
 * could say who it is. Units are dp from the camera, times milliseconds. Each is still at its end, and fits what stays
 * behind: 48 either side, and 70 below the status bar.
 */

internal const val LONE_MARBLE = 1_600
internal const val LONE_CAT = 1_900
internal const val LONE_SLOTH = 2_000

private val cord = Path()
private val stroke = CordStroke(7f)
private val thin = CordStroke(5.5f)
private val swirl = Stroke(2.6f, cap = StrokeCap.Round)

/** 1 until shortly before [end], where everything that still moves must have stopped. */
private fun calm(t: Float, end: Int) = 1 - smooth(t.span(end - 450f, end - 60f))

private fun DrawScope.byTheCamera(s: Stage, degrees: Float, draw: DrawScope.() -> Unit) {
    withTransform({
        translate(s.holeX, s.holeY)
        scale(s.dp, s.dp, Offset.Zero)
        rotate(degrees, Offset.Zero)
    }) { draw() }
    drawHole(s)
}

/** A marble drops out of the camera on its cord, is caught, and swings out. */
internal fun DrawScope.drawLoneMarble(t: Float, s: Stage, k: CordColors) {
    if (t <= 0) return drawHole(s)
    val calm = calm(t, LONE_MARBLE)
    val long = 46 * spring(t, 0.5f, 110f).let { mix(1f, it, calm) } + 75 * kick(t, 0.3f, 55f) * calm
    val angle = 42 * kick(t - 140, 0.13f, 75f) * calm
    val r = mix(4f, 15f, (long / 34).coerceIn(0f, 1f))
    byTheCamera(s, angle) {
        cord.rewind()
        cord.moveTo(0f, 0f)
        // It trails a little behind the swing.
        cord.quadraticTo(angle * 0.16f, long * 0.55f, 0f, long)
        drawCord(cord, k, stroke, lift = 0f, halo = Color.White)
        val at = Offset(0f, long)
        drawCircle(Color.White, r + 1.7f, at)
        drawFace(at, r, k)
        // The twist in the glass shows that it turns.
        rotate(long * 4 + angle * 3 - 70, at) {
            drawArc(k.shine, 20f, 95f, false, Offset(-r * 0.55f, long - r * 0.55f), Size(r * 1.1f, r * 1.1f), style = swirl)
            drawArc(k.shade, 200f, 95f, false, Offset(-r * 0.55f, long - r * 0.55f), Size(r * 1.1f, r * 1.1f), style = swirl)
        }
    }
}

/** A cat comes down sitting in a loop of cord, looks left and right, and settles, pleased. */
internal fun DrawScope.drawLoneCat(t: Float, s: Stage, k: CordColors) {
    if (t <= 0) return drawHole(s)
    val calm = calm(t, LONE_CAT)
    val down = mix(1f, spring(t, 0.5f, 130f), calm)
    val size = down.coerceIn(0.05f, 1f)
    val angle = 17 * kick(t - 120, 0.12f, 55f) * calm
    byTheCamera(s, angle) {
        // Past its length the cord gives, and the cat with it.
        val drop = (down - 1).coerceAtLeast(0f) * 60
        val wide = size * (1 - drop * 0.006f)
        fun x(v: Float) = v * wide
        fun y(v: Float) = v * size + drop
        cord.rewind()
        cord.moveTo(0f, 0f)
        cord.cubicTo(x(-9f), y(10f), x(-33f), y(22f), x(-29f), y(44f))
        cord.cubicTo(x(-25f), y(64f), x(25f), y(64f), x(29f), y(44f))
        cord.cubicTo(x(33f), y(22f), x(9f), y(10f), 0f, 0f)
        drawCord(cord, k, stroke, lift = 0f, halo = Color.White)
        val look = -smooth(t.span(480f, 580f)) + 2 * smooth(t.span(800f, 920f)) - smooth(t.span(1_120f, 1_220f))
        withTransform({
            translate(0f, y(39f))
            rotate(-angle * 0.7f + look * 5, Offset.Zero)
            scale(0.86f * size, 0.86f * size, Offset.Zero)
        }) { drawCatHead(k, Offset(3.6f * look, 0.5f), blink(t, 690f, 110f), pleased = t > 1_270) }
        for (side in -1..1 step 2) withTransform({
            translate(x(side * 13f), y(57.5f))
            scale(size, size, Offset.Zero)
        }) {
            drawOval(Color.White, Offset(-7.9f, -6f), Size(15.8f, 13f))
            drawPaw(k)
        }
    }
}

/** A sloth comes down on a loop of cord, waves once, slowly, is drawn up to the camera and falls asleep there. */
internal fun DrawScope.drawLoneSloth(t: Float, s: Stage, k: CordColors) {
    if (t <= 0) return drawHole(s)
    val calm = calm(t, LONE_SLOTH)
    val out = spring(t, 0.5f, 100f)
    val long = mix(20f, 74 * out, 1 - smooth(t.span(1_380f, 1_800f)))
    val size = 0.8f * (long / 20).coerceIn(0.05f, 1f)
    val angle = 9 * kick(t - 120, 0.14f, 50f) * calm
    val wave = smooth(t.span(480f, 640f)) - smooth(t.span(1_180f, 1_320f))
    byTheCamera(s, angle) {
        val hand = 13 * size
        cord.rewind()
        cord.moveTo(0f, 0f)
        cord.cubicTo(-2f, long * 0.5f, -hand - 5, long - 8 * size, -hand, long)
        // Through each hand without a corner, as one of them lets go to wave and shows what it held.
        cord.cubicTo(-hand + 5, long + 8 * size, hand - 5, long + 8 * size, hand, long)
        cord.cubicTo(hand + 5, long - 8 * size, 2f, long * 0.5f, 0f, 0f)
        drawCord(cord, k, thin, lift = 0f, halo = Color.White)
        withTransform({
            translate(0f, long)
            scale(size, size, Offset.Zero)
        }) {
            val lean = 10 * kick(t - 100, 0.13f, 70f) * calm - 8 * wave
            drawSloth(
                k,
                stretch = (7 * kick(t - 90, 0.16f, 210f) * calm).coerceAtLeast(-8f),
                lean = lean,
                wave = wave,
                swing = sin(t.span(600f, 1_200f) * 2 * PI.toFloat()),
                lids = mix(0.25f, 1f, smooth(t.span(1_500f, 1_850f))),
                turn = -7 * wave + 9 * smooth(t.span(1_500f, 1_850f)),
            )
            for (side in -1..1 step 2) if (side == -1 || wave <= 0f) withTransform({ translate(side * 13f, 0f) }) { drawClaws(k) }
        }
    }
}
