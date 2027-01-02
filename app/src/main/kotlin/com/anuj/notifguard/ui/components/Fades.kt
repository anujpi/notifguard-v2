package com.anuj.notifguard.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/** Fades a row out at whichever end has more to scroll to. */
internal fun Modifier.fadeSides(start: () -> Boolean, end: () -> Boolean): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val fade = BarFade.toPx()
        val from = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, fade)
        val to = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - fade, size.width)
        onDrawWithContent {
            drawContent()
            if (start()) drawRect(from, size = Size(fade, size.height), blendMode = BlendMode.DstIn)
            if (end()) drawRect(to, Offset(size.width - fade, 0f), Size(fade, size.height), blendMode = BlendMode.DstIn)
        }
    }
