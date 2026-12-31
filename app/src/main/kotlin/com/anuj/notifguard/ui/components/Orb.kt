package com.anuj.notifguard.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.ui.theme.colors

/**
 * The app's signature: a soft light in someone's aura.
 * @param energy 0 = asleep, 0.5 = resting, 1 = they just wrote. Drives brightness and glow.
 */
@Composable
fun Orb(aura: Aura, size: Dp, modifier: Modifier = Modifier, symbol: String? = null, energy: Float = 0.5f) {
    val c = aura.colors
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            drawCircle(Brush.radialGradient(listOf(c.core, c.edge, c.edge.copy(alpha = 0f))), alpha = 0.4f + 0.6f * energy)
        }
        if (symbol != null) Text(symbol, fontSize = (size.value * 0.36f).sp)
    }
}
