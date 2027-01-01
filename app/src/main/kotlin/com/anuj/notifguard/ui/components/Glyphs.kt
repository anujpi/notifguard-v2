package com.anuj.notifguard.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.ui.theme.LocalBoard

enum class Glyph { BACK, NEXT, PLUS, CLOSE, CHECK, LOCK, HOME, INBOX, SETTINGS, SEARCH, TRASH }

/** Square-cut icons on a 24 unit grid, as heavy as the type beside them. */
@Composable
fun GlyphIcon(glyph: Glyph, modifier: Modifier = Modifier, tint: Color = LocalBoard.current.ink, size: Dp = 22.dp) {
    Canvas(modifier.size(size)) {
        val u = this.size.width / 24f
        val stroke = Stroke(2.5f * u, cap = StrokeCap.Butt, join = StrokeJoin.Miter)
        fun line(vararg p: Float) {
            val path = Path().apply {
                moveTo(p[0] * u, p[1] * u)
                for (i in 2 until p.size step 2) lineTo(p[i] * u, p[i + 1] * u)
            }
            drawPath(path, tint, style = stroke)
        }
        fun ring(x: Float, y: Float, r: Float) = drawCircle(tint, r * u, Offset(x * u, y * u), style = stroke)
        fun box(x: Float, y: Float, w: Float, h: Float, r: Float) =
            drawRoundRect(tint, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u), style = stroke)
        when (glyph) {
            Glyph.BACK -> line(14.5f, 5f, 7.5f, 12f, 14.5f, 19f)
            Glyph.NEXT -> line(9.5f, 6f, 15.5f, 12f, 9.5f, 18f)
            Glyph.PLUS -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
            Glyph.CLOSE -> { line(6.5f, 6.5f, 17.5f, 17.5f); line(17.5f, 6.5f, 6.5f, 17.5f) }
            Glyph.CHECK -> line(5f, 12.5f, 10f, 17f, 19f, 7f)
            Glyph.LOCK -> {
                box(5.5f, 10.5f, 13f, 9.5f, 2.5f)
                drawArc(tint, 180f, 180f, false, Offset(8f * u, 4f * u), Size(8f * u, 8f * u), style = stroke)
                line(8f, 8f, 8f, 10.5f); line(16f, 8f, 16f, 10.5f)
            }
            Glyph.HOME -> { ring(12f, 12f, 8f); drawCircle(tint, 2.8f * u, Offset(12f * u, 12f * u)) }
            Glyph.INBOX -> { box(4f, 5f, 16f, 14f, 3.5f); line(4f, 13f, 8.5f, 13f, 10f, 15.5f, 14f, 15.5f, 15.5f, 13f, 20f, 13f) }
            Glyph.SETTINGS -> {
                line(4f, 8f, 11.5f, 8f); line(17.5f, 8f, 20f, 8f); ring(14.5f, 8f, 2.8f)
                line(4f, 16f, 6.5f, 16f); line(12.5f, 16f, 20f, 16f); ring(9.5f, 16f, 2.8f)
            }
            Glyph.SEARCH -> { ring(10.5f, 10.5f, 6f); line(15f, 15f, 19.5f, 19.5f) }
            Glyph.TRASH -> {
                line(5f, 7f, 19f, 7f); line(9.5f, 7f, 10f, 4.5f, 14f, 4.5f, 14.5f, 7f)
                line(7f, 7f, 8f, 19.5f, 16f, 19.5f, 17f, 7f)
            }
        }
    }
}
