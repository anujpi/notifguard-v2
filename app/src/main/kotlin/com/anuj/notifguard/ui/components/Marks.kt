package com.anuj.notifguard.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import com.anuj.notifguard.overlay.handDrawn

/** One of the app's own symbols as a flat mark, on a square of 100 with its middle at 0, 0. */
class SymbolPath internal constructor(internal val path: Path, internal val scale: Float)

private const val WEIGHT = 11f
private val pen = Stroke(WEIGHT, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val made = HashMap<String, SymbolPath?>()

/** The mark for [symbol], or null for an emoji he typed himself, which stays an emoji. Main thread only. */
fun symbolPath(symbol: String?): SymbolPath? = if (symbol == null) null else made.getOrPut(symbol) {
    handDrawn(symbol)?.let { line ->
        val path = Path()
        path.moveTo(line.startX, line.startY)
        for (c in line.curves) path.cubicTo(c[2], c[3], c[4], c[5], c[6], c[7])
        val box = path.getBounds()
        path.translate(Offset(-box.center.x, -box.center.y))
        SymbolPath(path, 100f / (maxOf(box.width, box.height) + WEIGHT))
    }
}

/** @param across how wide it may be, line and all */
fun DrawScope.drawSymbol(symbol: SymbolPath, at: Offset, across: Float, color: Color) {
    val scale = symbol.scale * across / 100f
    withTransform({
        translate(at.x, at.y)
        scale(scale, scale, Offset.Zero)
    }) { drawPath(symbol.path, color, style = pen) }
}

@Composable
fun SymbolMark(symbol: SymbolPath, size: Dp, color: Color, modifier: Modifier = Modifier) =
    Canvas(modifier.size(size)) { drawSymbol(symbol, center, this.size.minDimension, color) }
