package com.anuj.notifguard.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.ui.components.glow
import com.anuj.notifguard.ui.theme.AuraColors
import com.anuj.notifguard.ui.theme.GuardColors
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal typealias Drag = Animatable<Offset, AnimationVector2D>

internal fun Drag() = Animatable(Offset.Zero, Offset.VectorConverter)

/**
 * Dark glass that grows out of [from] (in this node's coordinates) into its laid-out bounds.
 * Width and height follow separate springs, which is what gives the squash and stretch.
 * The aura bleeds in from where the orb sits, [orbX] from the left edge.
 */
internal fun Modifier.glassCapsule(
    colors: AuraColors,
    orbX: androidx.compose.ui.unit.Dp,
    from: () -> Rect,
    wide: () -> Float,
    tall: () -> Float,
) = drawWithCache {
    val light = lightPaint(colors)
    val path = Path()
    val hairline = Stroke(1.dp.toPx())
    val rim = Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.24f), 0.4f to Color.White.copy(alpha = 0.06f), 1f to colors.edge.copy(alpha = 0.3f),
        endY = size.height,
    )
    val sheen = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.07f), 0.55f to Color.Transparent, endY = size.height)
    val tint = Brush.horizontalGradient(
        0f to colors.edge.copy(alpha = 0.22f), 0.55f to colors.edge.copy(alpha = 0.04f), 1f to Color.Transparent,
        endX = size.width,
    )
    onDrawWithContent {
        val start = from()
        val x = wide()
        val y = tall()
        val halfW = mix(start.width, size.width, x).coerceAtLeast(0f) / 2
        val halfH = mix(start.height, size.height, y).coerceAtLeast(0f) / 2
        val cx = mix(start.center.x, size.width / 2, x.coerceAtMost(1f))
        val cy = mix(start.center.y, size.height / 2, y.coerceAtMost(1.04f))
        val radius = CornerRadius(minOf(halfH, halfW, 32.dp.toPx()))
        path.rewind()
        path.addRoundRect(RoundRect(Rect(cx - halfW, cy - halfH, cx + halfW, cy + halfH), radius))

        val presence = x.coerceIn(0f, 1f)
        glow(light.night, cx, cy + 8.dp.toPx(), halfW * 1.12f, halfH * 1.55f, 0.55f * presence, BlendMode.SrcOver)
        glow(light.glowEdge, cx - halfW + orbX.toPx(), cy, 62.dp.toPx(), halfH * 1.7f, 0.5f * presence)
        drawPath(path, GuardColors.Ink, alpha = 0.96f)
        clipPath(path) {
            translate(cx - halfW) {
                drawRect(tint, Offset(0f, cy - halfH), size.copy(width = halfW * 2, height = halfH * 2))
                glow(light.glowEdge, orbX.toPx(), cy, 92.dp.toPx(), 70.dp.toPx(), 0.5f)
                glow(light.glowRich, 0f, cy, 26.dp.toPx(), halfH * 1.1f, 0.55f)
            }
            translate(top = cy - halfH) { drawRect(sheen, size = size.copy(height = halfH * 2)) }
            this@onDrawWithContent.drawContent()
        }
        drawPath(path, rim, style = hairline)
    }
}

/** Downward pull that gets heavier the further it goes. */
private fun rubber(distance: Float, limit: Float) = limit * (1 - 1 / (distance * 0.55f / limit + 1))

internal fun Modifier.bannerGestures(
    drag: Drag,
    scope: CoroutineScope,
    onPressed: (Boolean) -> Unit,
    onTap: () -> Unit,
    onPull: () -> Unit,
    onThrow: (target: Offset, velocity: Velocity) -> Unit,
) = pointerInput(drag) {
    awaitEachGesture {
        val down = awaitFirstDown()
        onPressed(true)
        val tracker = VelocityTracker()
        tracker.addPosition(down.uptimeMillis, down.position)
        var total = Offset.Zero
        var sideways: Boolean? = null
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            tracker.addPosition(change.uptimeMillis, change.position)
            total += change.positionChange()
            change.consume()
            if (sideways == null && total.getDistance() > viewConfiguration.touchSlop) sideways = abs(total.x) > abs(total.y)
            sideways?.let { horizontal ->
                val to = when {
                    horizontal -> Offset(total.x, 0f)
                    total.y < 0 -> Offset(0f, total.y)
                    else -> Offset(0f, rubber(total.y, 90.dp.toPx()))
                }
                scope.launch { drag.snapTo(to) }
            }
            if (!change.pressed) break
        }
        onPressed(false)
        val velocity = tracker.calculateVelocity()
        val fling = 800.dp.toPx()
        when {
            sideways == null -> onTap()
            sideways == true && (abs(total.x) > size.width * 0.32f || abs(velocity.x) > fling && velocity.x * total.x > 0) ->
                onThrow(Offset(if (total.x > 0) size.width * 1.2f else -size.width * 1.2f, 0f), velocity)
            sideways == false && (total.y < -36.dp.toPx() || velocity.y < -fling) ->
                onThrow(Offset(0f, -size.height - 120.dp.toPx()), velocity)
            else -> {
                if (sideways == false && total.y > 40.dp.toPx()) onPull()
                scope.launch { drag.animateTo(Offset.Zero, androidx.compose.animation.core.spring(0.62f, 420f)) }
            }
        }
    }
}
