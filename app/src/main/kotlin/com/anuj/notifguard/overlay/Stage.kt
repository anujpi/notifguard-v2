package com.anuj.notifguard.overlay

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.anuj.notifguard.ui.components.drawOrb
import com.anuj.notifguard.ui.components.glow
import com.anuj.notifguard.ui.components.glowBrush
import com.anuj.notifguard.ui.components.orbPaint
import com.anuj.notifguard.ui.theme.AuraColors
import com.anuj.notifguard.ui.theme.GuardColors

/**
 * The top of the screen in pixels: where the camera is and where the orb comes to rest.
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
    /** The private person's symbol sampled as unit-square points (x,y pairs around 0); null draws a heart. */
    val shape: FloatArray? = null,
    /** False when there is no centred cut-out to light up, so none is painted. */
    val camera: Boolean = true,
) {
    val orbX = holeX
    val orbY = statusBar + 30 * dp
    val orbRadius = 17 * dp

    /** How tall the light needs to be. */
    val height = orbY + 250 * dp

    internal val ribbons by lazy { Ribbons(this) }
    internal val dust by lazy { Dust(this) }

    fun withShape(points: FloatArray?) = Stage(width, dp, holeX, holeY, holeRadius, statusBar, points, camera)

    companion object {
        /** A 384 dp wide phone scaled into [width] pixels. */
        fun preview(width: Float, shape: FloatArray? = null): Stage {
            val dp = width / 384f
            return Stage(width, dp, width / 2, 17 * dp, 6 * dp, 34 * dp, shape)
        }
    }
}

internal val easeOut: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
internal val easeInOut: Easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
internal val easeFlow: Easing = CubicBezierEasing(0.45f, 0.05f, 0.3f, 1f)
internal val easeSpringy: Easing = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

/** 0 before [from], 1 after [to]. */
internal fun Float.span(from: Float, to: Float, easing: Easing? = null): Float {
    val t = ((this - from) / (to - from)).coerceIn(0f, 1f)
    return easing?.transform(t) ?: t
}

internal fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

internal class LightPaint(c: AuraColors) {
    val core = c.core
    val edge = c.edge
    val pale = lerp(c.core, Color.White, 0.65f)
    val rich = lerp(c.edge, c.core, 0.35f)
    val glowEdge = glowBrush(c.edge)
    val glowRich = glowBrush(rich)
    val glowPale = glowBrush(pale)
    val night = glowBrush(lerp(c.edge, GuardColors.Ink, 0.78f), 2.4f)
}

private val lights = HashMap<AuraColors, LightPaint>()
internal fun lightPaint(colors: AuraColors) = lights.getOrPut(colors) { LightPaint(colors) }

/** A soft dusk behind the light, so it still reads as light over a white app. */
internal fun DrawScope.drawDusk(s: Stage, p: LightPaint, strength: Float) {
    glow(p.night, s.holeX, s.holeY + 84 * s.dp, s.width * 0.9f, 215 * s.dp, 0.5f * strength, BlendMode.SrcOver)
}

/** The camera hole lighting up from behind. */
internal fun DrawScope.drawHoleLight(s: Stage, p: LightPaint, strength: Float) {
    if (strength <= 0f) return
    glow(p.glowEdge, s.holeX, s.holeY, s.holeRadius * (3f + 4f * strength), alpha = strength)
    glow(p.glowPale, s.holeX, s.holeY, s.holeRadius * 2.4f, alpha = strength)
    if (s.camera) drawCircle(Color.Black, s.holeRadius, Offset(s.holeX, s.holeY), strength)
}

/** The resting state every style ends in. [arrive] 0..1 blooms it into being. */
internal fun DrawScope.drawRestingOrb(s: Stage, p: LightPaint, colors: AuraColors, time: Float, arrive: Float) {
    if (arrive <= 0f) return
    val pop = easeSpringy.transform(arrive)
    val beat = 0.5f + 0.5f * kotlin.math.sin(time * 1.9f)
    drawDusk(s, p, 0.3f * arrive)
    glow(p.glowEdge, s.orbX, s.orbY, s.orbRadius * (2.6f + 0.5f * beat), alpha = 0.35f * arrive)
    drawOrb(orbPaint(colors), Offset(s.orbX, s.orbY), s.orbRadius * pop, time * 1.4f, 0.75f + 0.2f * beat, arrive.coerceAtMost(1f))
}
