package com.anuj.notifguard.overlay

import android.graphics.Paint
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint as LayerPaint
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.ui.components.rememberAmbientTime
import com.anuj.notifguard.ui.theme.colors

private const val HOLD = 2.2f
private const val FADE = 0.4f

/** Her animation on a miniature top of screen, looping, for the editor. */
@Composable
fun PrivateAnimationPreview(style: PrivateStyle, aura: Aura, symbol: String?, modifier: Modifier = Modifier) {
    val colors = aura.colors
    val shape = remember(symbol) { sampleSymbol(symbol) }
    val clock = rememberAmbientTime()
    // Read unobserved, or the whole preview would recompose every frame.
    val start = remember(style) { Snapshot.withoutReadObservation { clock.floatValue } }
    val reduced = LocalReducedMotion.current
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(384f / 280f)
            .clipToBounds()
            .drawWithCache {
                val stage = Stage.preview(size.width, shape)
                val emoji = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = stage.orbRadius * 1.2f
                    textAlign = Paint.Align.CENTER
                }
                val duration = style.durationMillis / 1000f
                val layer = LayerPaint()
                onDrawBehind {
                    val t = if (reduced) duration else (clock.floatValue - start) % (duration + HOLD)
                    val alpha = ((duration + HOLD - t) / FADE).coerceIn(0f, 1f)
                    val progress = (t / duration).coerceAtMost(1f)
                    layer.alpha = alpha
                    drawContext.canvas.saveLayer(Rect(Offset.Zero, size), layer)
                    drawPrivate(style, progress, clock.floatValue, stage, colors)
                    if (symbol != null) {
                        emoji.alpha = (255 * progress.span(0.9f, 1f)).toInt()
                        drawIntoCanvas { it.nativeCanvas.drawText(symbol, stage.orbX, stage.orbY - (emoji.ascent() + emoji.descent()) / 2, emoji) }
                    }
                    drawContext.canvas.restore()
                    drawCircle(Color.Black, stage.holeRadius, Offset(stage.holeX, stage.holeY))
                }
            },
    )
}
