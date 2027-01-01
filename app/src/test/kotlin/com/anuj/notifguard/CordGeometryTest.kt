package com.anuj.notifguard

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.overlay.Stage
import com.anuj.notifguard.overlay.drawPrivate
import com.anuj.notifguard.overlay.durationMillis
import com.anuj.notifguard.overlay.sampleSymbol
import com.anuj.notifguard.overlay.suggestedSymbols
import com.anuj.notifguard.ui.theme.cord
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import androidx.compose.ui.graphics.Canvas as ComposeCanvas

/** A cord bends; it does not fold. Every frame of the private animations is held to that, point by point. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CordGeometryTest {

    private val frame = Bitmap.createBitmap(1152, 750, Bitmap.Config.ARGB_8888)

    private fun play(style: PrivateStyle, stage: Stage, look: (ms: Int) -> Unit) {
        stage.prepare(style)
        for (ms in 0..style.durationMillis step 8) {
            CanvasDrawScope().draw(Density(3f), LayoutDirection.Ltr, ComposeCanvas(frame.asImageBitmap()), Size(1152f, 750f)) {
                drawPrivate(style, ms / style.durationMillis.toFloat(), stage, Aura.ROSE.cord)
            }
            look(ms)
        }
    }

    /** Degrees the line turns between coming in as (ax, ay) and going on as (bx, by). */
    private fun turn(ax: Float, ay: Float, bx: Float, by: Float): Float =
        Math.toDegrees(abs(atan2(ax * by - ay * bx, ax * bx + ay * by)).toDouble()).toFloat()

    /** The sharpest turn among the first [count] points; points closer than [apart] pixels are taken as one. */
    private fun sharpest(x: FloatArray, y: FloatArray, count: Int, apart: Float = 1.5f): Float {
        var px = x[0]
        var py = y[0]
        var dx = 0f
        var dy = 0f
        var worst = 0f
        for (i in 1 until count) {
            val ex = x[i] - px
            val ey = y[i] - py
            if (hypot(ex, ey) < apart) continue
            if (dx != 0f || dy != 0f) worst = maxOf(worst, turn(dx, dy, ex, ey))
            dx = ex
            dy = ey
            px = x[i]
            py = y[i]
        }
        return worst
    }

    @Test fun thePlugsCordNeverFolds() {
        val stage = Stage.preview(1152f)
        play(PrivateStyle.AFTERGLOW, stage) { ms ->
            val cord = stage.plugIn.strand
            val worst = sharpest(cord.x, cord.y, cord.size)
            assertTrue("plug-in turns $worst degrees at $ms ms", worst <= 35f)
        }
    }

    @Test fun theWoundCordNeverFolds() {
        val stage = Stage.preview(1152f)
        play(PrivateStyle.HEARTBEAT, stage) { ms ->
            val cord = stage.wind.strand
            // Nothing is laid out before the throw.
            if (ms == 0) return@play
            val worst = sharpest(cord.x, cord.y, cord.filled)
            assertTrue("wind turns $worst degrees at $ms ms", worst <= 25f)
        }
    }

    /**
     * A drawing has corners of its own (a star's points, a line run back over), so each frame is held to the
     * drawing at rest: swinging, shrinking and the give in what was just laid may not sharpen any of them.
     */
    @Test fun theDrawingCordNeverFoldsWhereTheDrawingDoesNot() {
        for (symbol in listOf<String?>(null) + suggestedSymbols + listOf("⚡", "🎸")) {
            val stage = Stage.preview(1152f, sampleSymbol(symbol))
            val cord by lazy { stage.draw.strand }
            var rest = FloatArray(0)
            fun turns() = FloatArray(cord.size) { i ->
                if (i == 0 || i == cord.size - 1) 0f else turn(
                    cord.x[i] - cord.x[i - 1], cord.y[i] - cord.y[i - 1], cord.x[i + 1] - cord.x[i], cord.y[i + 1] - cord.y[i],
                )
            }
            play(PrivateStyle.STARDUST, stage) { }
            rest = turns()
            // The plain loop has no corners at all.
            if (symbol == null) assertTrue("the loop turns ${rest.max()} degrees at rest", rest.max() <= 20f)
            play(PrivateStyle.STARDUST, stage) { ms ->
                if (ms == 0) return@play
                val now = turns()
                val worst = now.indices.maxOf { now[it] - rest[it] }
                assertTrue("$symbol turns $worst degrees more than at rest at $ms ms", worst <= 20f)
            }
        }
    }
}
