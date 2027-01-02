package com.anuj.notifguard.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.ui.screens.Quiet
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.Paint
import com.anuj.notifguard.ui.theme.Rubber
import com.anuj.notifguard.ui.theme.Steel
import com.anuj.notifguard.ui.theme.StrangerCord

/**
 * The Quiet box seen from the front, standing on whatever is below it.
 *
 * @param count unread messages in it, null while they are still being read
 */
@Composable
fun QuietFront(count: Int?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val board = LocalBoard.current
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val jump = remember { Animatable(1f) }
    var seen by remember { mutableStateOf(count) }
    val still = LocalReducedMotion.current
    LaunchedEffect(count) {
        val grew = count != null && seen.let { it != null && count > it }
        seen = count
        if (!grew || still) return@LaunchedEffect
        jump.snapTo(1.2f)
        jump.animateTo(1f, spring(0.45f, 420f))
    }
    val says = when (count) {
        null -> "Quiet box"
        0 -> "Quiet box, nothing new"
        1 -> "Quiet box, 1 new message"
        else -> "Quiet box, $count new messages"
    }
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clickable(touch, null, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = says }
            .offset { IntOffset(0, if (pressed) 2.dp.roundToPx() else 0) }
            .drawWithCache {
                val corner = CornerRadius(5.dp.toPx())
                val shape = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), topLeft = corner, topRight = corner)) }
                // Steel on yellow has nothing to set it off.
                val edge = if (board.isLight) Stroke(4.dp.toPx()) else null
                val lip = 3.dp.toPx()
                val foot = 4.dp.toPx()
                onDrawBehind {
                    clipPath(shape) {
                        drawRect(Steel)
                        drawRect(Paint, size = Size(size.width, lip))
                        drawRect(Quiet, Offset(0f, size.height - foot), Size(size.width, foot))
                        // Twice as wide as it shows: the outer half is clipped away.
                        if (edge != null) drawPath(shape, board.line, style = edge)
                    }
                }
            }
            .heightIn(min = 52.dp)
            .padding(horizontal = Side - 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Quiet box", Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.titleMedium, color = Rubber, maxLines = 1)
        if (count != null && count > 0) {
            Box(
                Modifier
                    .graphicsLayer {
                        scaleX = jump.value
                        scaleY = jump.value
                    }
                    .drawBehind { drawRoundRect(Rubber, cornerRadius = CornerRadius(5.dp.toPx())) }
                    .defaultMinSize(32.dp, 26.dp)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (count > 999) "999+" else "$count", style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), color = Paint, maxLines = 1)
            }
        }
    }
}

/**
 * Everyone else's one cord, from the camera down the left margin into the box that stands [front] pixels up from the
 * bottom. It belongs to the page, not to what scrolls on it, so only its bend moves.
 *
 * @param scrolled pixels the page has moved up
 * @param gone 0..1: how much of it has gone back into the camera, as when nothing is held back
 */
fun Modifier.leftCord(camera: Camera, rim: Color, scrolled: () -> Float, gone: () -> Float, front: () -> Int): Modifier = drawWithCache {
    val dp = 1.dp.toPx()
    val stroke = CordStroke(5 * dp)
    val x = 14 * dp
    val turn = 96 * dp
    val far = size.height * 20
    val cx = camera.x.toPx()
    val cy = camera.y.toPx()
    val whole = Path().apply {
        moveTo(cx, cy)
        cubicTo(cx, cy + 40 * dp, x, 44 * dp, x, turn)
        lineTo(x, far)
    }
    val measure = PathMeasure().apply { setPath(whole, false) }
    val bend = measure.length - (far - turn)
    val part = Path()
    onDrawBehind {
        val back = gone()
        if (back >= 1f) return@onDrawBehind
        val up = scrolled()
        // A little past the lip, under the front, so no gap shows when that sinks.
        val lip = size.height - front() + 6 * dp
        val path = if (back <= 0f) whole else part.also {
            it.rewind()
            measure.getSegment(0f, (bend + lip + up - turn) * (1 - back), it, true)
        }
        clipRect(bottom = lip) { translate(top = -up) { drawCord(path, StrangerCord, stroke, halo = rim) } }
    }
}
