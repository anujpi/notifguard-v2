package com.anuj.notifguard.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.ui.theme.AuraColors
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.colors
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * The app's signature: a soft light in someone's aura.
 * @param energy 0 = asleep, 0.5 = resting, 1 = they just wrote. Drives brightness and glow.
 */
@Composable
fun Orb(aura: Aura, size: Dp, modifier: Modifier = Modifier, symbol: String? = null, energy: Float = 0.5f) {
    val paint = orbPaint(aura.colors)
    val level = animateFloatAsState(energy.coerceIn(0f, 1f), spring(0.6f, Spring.StiffnessVeryLow), label = "energy")
    val time = rememberAmbientTime { 0.6f + 1.4f * level.value }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            drawOrb(paint, center, this.size.minDimension * 0.31f, time.floatValue, level.value)
        }
        if (symbol != null) Text(symbol, fontSize = with(LocalDensity.current) { (size * 0.3f).toSp() })
    }
}

/** Seconds of ambient motion, advancing [speed] times faster than the clock. Holds still under reduced motion. */
@Composable
internal fun rememberAmbientTime(speed: () -> Float = { 1f }): FloatState {
    val time = remember { mutableFloatStateOf(1.7f) }
    val rate by rememberUpdatedState(speed)
    if (!LocalReducedMotion.current) LaunchedEffect(Unit) {
        var last = 0L
        while (true) withInfiniteAnimationFrameNanos { now ->
            if (last != 0L) time.floatValue += (now - last) / 1e9f * rate()
            last = now
        }
    }
    return time
}

private const val U = 100f

/** A gaussian falloff: it reaches zero smoothly, so there is never a visible disc edge. */
internal fun glowBrush(color: Color, sharpness: Float = 4.5f): Brush {
    val floor = exp(-sharpness)
    val stops = Array(17) { i ->
        val t = i / 16f
        t to color.copy(alpha = color.alpha * ((exp(-sharpness * t * t) - floor) / (1 - floor)).coerceAtLeast(0f))
    }
    return Brush.radialGradient(*stops, center = Offset.Zero, radius = U)
}

/** Draws a [glowBrush] centred at x,y with radii rx,ry. */
internal fun DrawScope.glow(brush: Brush, x: Float, y: Float, rx: Float, ry: Float = rx, alpha: Float = 1f, blend: BlendMode = BlendMode.Plus) {
    if (alpha <= 0.003f || rx <= 0f || ry <= 0f) return
    withTransform({ translate(x, y); scale(rx / U, ry / U, Offset.Zero) }) {
        drawCircle(brush, U, Offset.Zero, alpha.coerceAtMost(1f), blendMode = blend)
    }
}

/** Every brush one aura needs, built once in a 100 px space and scaled when drawn. */
internal class OrbPaint(c: AuraColors) {
    private val deep = lerp(c.edge, Color(0xFF12060E), 0.62f)
    val halo = glowBrush(c.edge, 3.6f)
    val body = Brush.radialGradient(
        0f to lerp(c.core, c.edge, 0.45f), 0.3f to lerp(c.core, c.edge, 0.75f), 0.55f to c.edge,
        0.68f to lerp(c.edge, deep, 0.2f).copy(alpha = 0.93f), 0.75f to c.edge.copy(alpha = 0.78f),
        0.82f to c.edge.copy(alpha = 0.52f), 0.89f to c.edge.copy(alpha = 0.26f), 0.95f to c.edge.copy(alpha = 0.08f),
        1f to c.edge.copy(alpha = 0f),
        center = Offset.Zero, radius = U,
    )
    val shade = glowBrush(deep, 2f)
    val lobeCore = glowBrush(c.core, 3.5f)
    val lobeEdge = glowBrush(lerp(c.edge, c.core, 0.3f), 3.5f)
    val hot = glowBrush(lerp(c.core, Color.White, 0.75f), 4f)
    val rim = Brush.sweepGradient(
        0f to c.core.copy(alpha = 0f), 0.2f to lerp(c.core, Color.White, 0.3f), 0.45f to c.core.copy(alpha = 0f),
        0.62f to c.edge.copy(alpha = 0f), 0.74f to c.core.copy(alpha = 0.45f), 0.9f to c.core.copy(alpha = 0f),
        1f to c.core.copy(alpha = 0f), center = Offset.Zero,
    )
    val rimStrokes = arrayOf(Stroke(26f), Stroke(19f), Stroke(13f), Stroke(8f), Stroke(4.5f), Stroke(2f))
}

private val paints = HashMap<AuraColors, OrbPaint>()
internal fun orbPaint(colors: AuraColors) = paints.getOrPut(colors) { OrbPaint(colors) }

/** A small planet of light whose body has radius [radius]; the halo reaches about twice that. */
internal fun DrawScope.drawOrb(p: OrbPaint, at: Offset, radius: Float, time: Float, energy: Float, alpha: Float = 1f) {
    if (alpha <= 0.003f || radius <= 0f) return
    val breath = sin(time * 1.7f)
    val r = radius * (1f + 0.025f * breath)
    val x = at.x
    val y = at.y
    glow(p.halo, x, y, r * (1.8f + 0.3f * energy + 0.06f * breath), alpha = alpha * (0.18f + 0.45f * energy))
    glow(p.body, x, y, r * 1.2f, alpha = alpha * (0.72f + 0.28f * energy), blend = BlendMode.SrcOver)

    // A blob that orbits off centre while its long axis turns, which is what reads as liquid.
    fun lobe(brush: Brush, speed: Float, phase: Float, orbit: Float, rx: Float, ry: Float, a: Float, blend: BlendMode = BlendMode.Plus) {
        val angle = time * speed + phase
        withTransform({
            translate(x + cos(angle) * r * orbit, y + sin(angle) * r * orbit * 0.85f)
            rotate(angle * 57.3f + 90f + 20f * sin(time * 0.7f + phase), Offset.Zero)
        }) { glow(brush, 0f, 0f, r * rx, r * ry, alpha * a, blend) }
    }
    lobe(p.shade, 0.23f, 0.7f, 0.56f, 1.02f, 0.62f, 0.66f, BlendMode.SrcOver)
    lobe(p.lobeEdge, -0.41f, 2.9f, 0.36f, 0.92f, 0.36f, 0.3f + 0.3f * energy)
    lobe(p.lobeCore, 0.57f, 4.2f, 0.3f, 0.78f, 0.3f, 0.12f + 0.26f * energy)
    lobe(p.lobeCore, -0.29f, 5.9f, 0.56f, 0.6f, 0.18f, 0.18f + 0.22f * energy)
    val hx = x - r * (0.2f + 0.06f * sin(time * 0.8f))
    val hy = y - r * (0.24f + 0.05f * cos(time * 0.6f))
    glow(p.lobeCore, hx, hy, r * 0.72f, alpha = alpha * (0.18f + 0.34f * energy))
    glow(p.hot, hx - r * 0.04f, hy - r * 0.03f, r * 0.44f, r * 0.34f, alpha * (0.18f + 0.52f * energy))

    withTransform({ translate(x, y); rotate(time * 14f + 130f, Offset.Zero); scale(r / U, r / U, Offset.Zero) }) {
        // Stacked thin-to-wide arcs fake a blurred edge light.
        p.rimStrokes.forEachIndexed { i, stroke ->
            val inset = 74f + 1.6f * i
            drawArc(
                p.rim, 0f, 360f, false, Offset(-inset, -inset), Size(inset * 2, inset * 2),
                alpha = alpha * (0.3f + 0.3f * energy) * (0.05f + 0.024f * i), style = stroke, blendMode = BlendMode.Plus,
            )
        }
    }
}
