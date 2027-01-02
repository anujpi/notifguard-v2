package com.anuj.notifguard.overlay

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.ui.components.drawSocket
import com.anuj.notifguard.ui.theme.Steel
import com.anuj.notifguard.ui.theme.SteelDark

/**
 * The top of the screen in pixels: where the camera is and how big the scene is drawn.
 * [dp] is pixels per design unit, so a preview can shrink the whole scene.
 */
class Stage(
    val width: Float,
    val dp: Float,
    val holeX: Float,
    val holeY: Float,
    val holeRadius: Float,
    /** Bottom of the status bar; nothing touchable can sit above it. */
    val statusBar: Float,
    /** The line that draws the private person's symbol, see [sampleSymbol]; null ties the plain loop. */
    private val line: Lazy<FloatArray?> = lazyOf(null),
    /** False when there is no centred cut-out, so a socket is drawn for the cord to go into. */
    val camera: Boolean = true,
) {
    internal val shape get() = line.value

    /** How tall the animation's window needs to be. */
    val height = statusBar + 250 * dp

    /** How tall the window that stays behind is: every ending fits inside it. */
    val restHeight = statusBar + 70 * dp

    internal val plugIn by lazy { PlugInScene(this) }
    internal val wind by lazy { WindScene(this) }
    internal val draw by lazy { DrawScene(this) }

    /** Works out the geometry for [style] ahead of the first frame. Call it off the main thread. */
    fun prepare(style: PrivateStyle) {
        when (style) {
            PrivateStyle.AFTERGLOW -> plugIn.prepare()
            PrivateStyle.HEARTBEAT -> wind
            PrivateStyle.STARDUST -> draw
            PrivateStyle.MARBLE, PrivateStyle.CAT, PrivateStyle.SLOTH -> Unit
        }
    }

    /** Finding the line takes a while for an emoji he typed, so that waits for [prepare]. */
    fun withSymbol(symbol: String?) = Stage(width, dp, holeX, holeY, holeRadius, statusBar, lazy { sampleSymbol(symbol) }, camera)

    /** Scene units (dp from the camera) to pixels. */
    internal fun px(x: Float) = holeX + x * dp
    internal fun py(y: Float) = holeY + y * dp

    companion object {
        /** [across] dp of a phone's top, its camera in the middle, scaled into [width] pixels. */
        fun preview(width: Float, shape: FloatArray? = null, across: Float = 384f): Stage {
            val dp = width / across
            return Stage(width, dp, width / 2, 17 * dp, 6 * dp, 34 * dp, lazyOf(shape))
        }
    }
}

internal val easeOut: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
internal val easeInOut: Easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
internal val easeIn: Easing = CubicBezierEasing(0.5f, 0f, 0.85f, 0.4f)

/** 0 before [from], 1 after [to]. */
internal fun Float.span(from: Float, to: Float, easing: Easing? = null): Float {
    val t = ((this - from) / (to - from)).coerceIn(0f, 1f)
    return easing?.transform(t) ?: t
}

internal fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** A cord as a row of points in pixels, and the path through them. Refilled every frame. */
internal class Strand(val size: Int) {
    val x = FloatArray(size)
    val y = FloatArray(size)
    private val path = Path()

    /** How many points hold something; a cord still on its way in has not filled them all. */
    var filled = size

    /** A line through the points from [from] to [to]; both may fall between two points. */
    fun path(from: Float = 0f, to: Float = size - 1f, smooth: Boolean = true): Path {
        path.rewind()
        val a = from.coerceIn(0f, size - 1f)
        val b = to.coerceIn(a, size - 1f)
        val first = a.toInt()
        val last = b.toInt()
        path.moveTo(at(x, a), at(y, a))
        // A curve through every point (Catmull-Rom), so no corner shows between them.
        for (i in first until last) {
            // Points close enough to need no curve, where corners must stay corners.
            if (i < a || !smooth) {
                path.lineTo(x[i + 1], y[i + 1])
                continue
            }
            val before = maxOf(i - 1, 0)
            val after = minOf(i + 2, filled - 1)
            path.cubicTo(
                x[i] + (x[i + 1] - x[before]) / 6, y[i] + (y[i + 1] - y[before]) / 6,
                x[i + 1] - (x[after] - x[i]) / 6, y[i + 1] - (y[after] - y[i]) / 6,
                x[i + 1], y[i + 1],
            )
        }
        if (b > last) path.lineTo(at(x, b), at(y, b))
        return path
    }

    /** The point [length] pixels of line short of the far end. */
    fun back(length: Float): Float {
        var left = length
        for (i in filled - 1 downTo 1) {
            val step = kotlin.math.hypot(x[i] - x[i - 1], y[i] - y[i - 1])
            if (step >= left) return i - left / step.coerceAtLeast(0.001f)
            left -= step
        }
        return 0f
    }

    fun at(v: FloatArray, i: Float): Float {
        val k = i.toInt().coerceIn(0, size - 2)
        return mix(v[k], v[k + 1], (i - k).coerceIn(0f, 1f))
    }
}

/** What the cord goes into. The camera is black glass already; a phone without one gets a socket. */
internal fun DrawScope.drawHole(s: Stage) {
    val at = Offset(s.holeX, s.holeY)
    if (s.camera) drawCircle(Color.Black, s.holeRadius, at) else drawSocket(at, 9 * s.dp, Color.White)
}

/** How far the steel reaches past the cord it ends, in cord widths; its round end is on top of that. */
internal const val TIP = 0.85f

/** The steel end of a bare cord, pointing along ([dx], [dy]). */
internal fun DrawScope.drawTip(x: Float, y: Float, dx: Float, dy: Float, width: Float, out: Float = 1f) {
    if (out <= 0f) return
    // Narrower too as it draws in, so that the last of it is inside the cord.
    val thick = width * mix(0.6f, 1f, out)
    val len = kotlin.math.hypot(dx, dy).coerceAtLeast(0.001f)
    val ux = dx / len
    val uy = dy / len
    val end = Offset(x + ux * width * TIP * out, y + uy * width * TIP * out)
    drawLine(Color.White, Offset(x, y), end, thick * 0.95f)
    drawCircle(Color.White, thick * 0.475f, end)
    drawLine(SteelDark, Offset(x, y), end, thick * 0.62f)
    drawCircle(SteelDark, thick * 0.31f, end)
    drawLine(Steel, Offset(x, y), end, thick * 0.3f)
}
