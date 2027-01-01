package com.anuj.notifguard.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.PlateShape
import com.anuj.notifguard.ui.theme.cord

private val Dark = Color(0xFF101214)
private val DarkRow = Color(0xFF2A2E33)
private val LightRow = Color(0xFFD9DCDF)

/** Her animation on a miniature top of screen, half over a dark app and half over a light one. Tap to play again. */
@Composable
fun PrivateAnimationPreview(style: PrivateStyle, aura: Aura, symbol: String?, modifier: Modifier = Modifier) {
    val colors = aura.cord
    val shape = remember(symbol) { sampleSymbol(symbol) }
    val reduced = LocalReducedMotion.current
    val progress = remember { Animatable(0f) }
    var plays by remember { mutableIntStateOf(0) }
    LaunchedEffect(style, shape, plays, reduced) {
        if (reduced) return@LaunchedEffect progress.snapTo(1f)
        progress.snapTo(0f)
        progress.animateTo(1f, tween(style.durationMillis, easing = LinearEasing))
    }
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(384f / 250f)
            .clip(PlateShape)
            .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Play again") { plays++ }
            .drawWithCache {
                val stage = Stage.preview(size.width, shape)
                stage.prepare(style)
                val dp = stage.dp
                val whole = Rect(Offset.Zero, size)
                // The same see-through the window system gives it over another app.
                val layer = Paint().apply { alpha = 0.8f }
                onDrawBehind {
                    val half = size.width / 2
                    drawRect(Dark, size = Size(half, size.height))
                    drawRect(Color.White, Offset(half, 0f), Size(half, size.height))
                    for (i in 0..3) {
                        val top = (56 + i * 50) * dp
                        for (side in 0..1) {
                            val x = side * half
                            val tone = if (side == 0) DarkRow else LightRow
                            drawCircle(tone, 14 * dp, Offset(x + 30 * dp, top + 16 * dp))
                            drawRoundRect(tone, Offset(x + 54 * dp, top + 6 * dp), Size((70 + i * 29 % 50) * dp, 7 * dp), CornerRadius(3 * dp))
                            drawRoundRect(tone, Offset(x + 54 * dp, top + 21 * dp), Size((100 + i * 41 % 30) * dp, 7 * dp), CornerRadius(3 * dp))
                        }
                    }
                    drawContext.canvas.saveLayer(whole, layer)
                    drawPrivate(style, progress.value, stage, colors)
                    drawContext.canvas.restore()
                }
            },
    )
}
