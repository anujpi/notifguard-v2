package com.anuj.notifguard.ui.components

import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.colors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The guard switch: a glass marble holding the light of everyone you picked. Dark when off. */
@Composable
fun GuardOrb(on: Boolean, auras: List<Aura>, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier, diameter: Dp = 184.dp) {
    val reduced = LocalReducedMotion.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val light by animateFloatAsState(if (on) 1f else 0f, spring(stiffness = 90f), label = "light")
    val scale by animateFloatAsState(
        if (pressed) 0.93f else if (on) 1f else 0.94f,
        spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMediumLow),
        label = "scale",
    )
    val ripple = remember { Animatable(1f) }
    var last by remember { mutableStateOf(on) }
    LaunchedEffect(on) {
        if (on != last) {
            last = on
            if (!reduced) {
                ripple.snapTo(0f)
                ripple.animateTo(1f, tween(900))
            }
        }
    }
    val time = rememberAmbientTime { 0.8f }
    val lights = auras.distinct().ifEmpty { listOf(Aura.EMBER) }.take(4)
    Box(
        modifier.size(diameter * 1.26f),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(diameter * 1.26f)) {
            val r = diameter.toPx() / 2 * scale
            val c = center
            val lead = lights.first().colors.edge
            val t = time.floatValue
            // Asleep: an empty glass with one ember left in it.
            if (light < 0.99f) {
                drawCircle(Brush.radialGradient(listOf(Color(0xFF231C1F), Color(0xFF110E0F)), c - Offset(0f, r * 0.4f), r * 1.6f), r, c, alpha = 1f - light)
                drawCircle(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.04f)), c.y - r, c.y + r),
                    r, c, alpha = 1f - light, style = Stroke(1.2.dp.toPx()),
                )
                glow(orbPaint(lights.first().colors).halo, c.x, c.y, r * 0.3f, alpha = 0.8f * (1f - light))
                drawCircle(lead.copy(alpha = 1f - light), 4.dp.toPx(), c)
            }
            drawOrb(orbPaint(lights.first().colors), c, r * 0.9f, t, light * 0.7f, alpha = light)
            // Everyone else you picked swims inside the same glass: soft colour, no edges of their own.
            val glass = Path().apply { addOval(Rect(c, r * 0.97f)) }
            clipPath(glass) {
                lights.drop(1).forEachIndexed { i, aura ->
                    val p = orbPaint(aura.colors)
                    val angle = t * 0.35f + 2f * PI.toFloat() * i / (lights.size - 1) + 0.5f
                    val x = c.x + cos(angle) * r * 0.62f
                    val y = c.y + sin(angle) * r * 0.62f
                    glow(p.halo, x, y, r * 1.25f, alpha = light, blend = BlendMode.SrcOver)
                    glow(p.lobeCore, x - cos(angle) * r * 0.12f, y - sin(angle) * r * 0.12f, r * 0.55f, alpha = 0.5f * light)
                }
                drawCircle(Brush.radialGradient(0.72f to Color.Transparent, 1f to Color(0x8C0C0A0B), center = c, radius = r), r, c, alpha = light)
            }
            glow(orbPaint(lights.first().colors).hot, c.x - r * 0.3f, c.y - r * 0.38f, r * 0.36f, r * 0.24f, alpha = 0.4f * light)
            drawCircle(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0.03f)), c.y - r, c.y + r),
                r * 0.97f, c, alpha = light, style = Stroke(1.2.dp.toPx()),
            )
            if (ripple.value < 1f) {
                val reach = size.minDimension * 0.62f
                drawCircle(
                    lead.copy(alpha = 0.6f * (1f - ripple.value)),
                    r + (reach - r) * ripple.value, c, style = Stroke(2.dp.toPx() * (1f - ripple.value) + 1f),
                )
            }
        }
        Box(
            Modifier
                .size(diameter)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(CircleShape)
                .toggleable(value = on, interactionSource = source, indication = null, role = Role.Switch) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggle(it)
                }
                .semantics {
                    contentDescription = "Guard"
                    stateDescription = if (on) "On" else "Off"
                },
        )
    }
}
