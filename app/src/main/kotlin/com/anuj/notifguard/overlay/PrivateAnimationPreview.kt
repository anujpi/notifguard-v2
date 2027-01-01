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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.cord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Dark = Color(0xFF101214)
private val DarkRow = Color(0xFF2A2E33)
private val LightRow = Color(0xFFD9DCDF)

/** How much of a phone's top each of the two shows, in dp: its width and depth. */
private const val ACROSS = 220f
private const val DEEP = 226f

/** What has to be worked out before it can play. */
private class Ready(val style: PrivateStyle, val symbol: String?, val shape: FloatArray?)

/** Her animation on two small phone tops, one showing a dark app and one a light one. Tap to play again. */
@Composable
fun PrivateAnimationPreview(style: PrivateStyle, aura: Aura, symbol: String?, modifier: Modifier = Modifier) {
    val colors = aura.cord
    val context = LocalContext.current
    val held = remember { context.heldAlpha() }
    val lit = remember(colors) { colors.lit(held) }
    val reduced = LocalReducedMotion.current
    val progress = remember { Animatable(0f) }
    val rise = remember { Animatable(0f) }
    var plays by remember { mutableIntStateOf(0) }
    val worked by produceState<Ready?>(null, style, symbol) {
        value = withContext(Dispatchers.Default) {
            val shape = sampleSymbol(symbol)
            Stage.preview(ACROSS, shape, ACROSS).prepare(style)
            Ready(style, symbol, shape)
        }
    }
    val ready = worked?.takeIf { it.style == style && it.symbol == symbol }
    LaunchedEffect(ready, plays, reduced) {
        rise.snapTo(if (reduced) 1f else 0f)
        progress.snapTo(if (reduced) 1f else 0f)
        if (ready == null || reduced) return@LaunchedEffect
        progress.animateTo(1f, tween(style.durationMillis, easing = LinearEasing))
        rise.animateTo(1f, tween(300))
    }
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(2 * ACROSS / DEEP)
            .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Play again") { plays++ }
            .drawWithCache {
                val gap = 12.dp.toPx()
                val wide = (size.width - gap) / 2
                val stage = Stage.preview(wide, ready?.shape, ACROSS)
                val dp = stage.dp
                val round = CornerRadius(28 * dp)
                // The top of a phone: round shoulders, and cut off below.
                val phone = Path().apply {
                    addRoundRect(RoundRect(0f, 0f, wide, size.height, topLeftCornerRadius = round, topRightCornerRadius = round))
                }
                val whole = Rect(Offset.Zero, Size(wide, size.height))
                val layer = Paint()
                onDrawBehind {
                    // The same see-through the window system gives it over another app, until it rests.
                    layer.alpha = mix(held, 1f, rise.value)
                    val cord = if (rise.value < 0.5f) lit else colors
                    for (side in 0..1) translate(left = side * (wide + gap)) {
                        clipPath(phone) {
                            drawRect(if (side == 0) Dark else Color.White, size = whole.size)
                            val tone = if (side == 0) DarkRow else LightRow
                            for (i in 0..3) {
                                val top = (56 + i * 50) * dp
                                drawCircle(tone, 14 * dp, Offset(30 * dp, top + 16 * dp))
                                drawRoundRect(tone, Offset(54 * dp, top + 6 * dp), Size((70 + i * 29 % 50) * dp, 7 * dp), CornerRadius(3 * dp))
                                drawRoundRect(tone, Offset(54 * dp, top + 21 * dp), Size((100 + i * 41 % 30) * dp, 7 * dp), CornerRadius(3 * dp))
                            }
                            drawContext.canvas.saveLayer(whole, layer)
                            if (ready != null) drawPrivate(style, progress.value, stage, cord)
                            drawContext.canvas.restore()
                            // The lens is the phone's own glass: nothing shows through it.
                            drawHole(stage)
                        }
                    }
                }
            },
    )
}
