package com.anuj.notifguard.ui.theme

import android.provider.Settings
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anuj.notifguard.R
import com.anuj.notifguard.core.Aura

object GuardColors {
    val Ink = Color(0xFF0C0A0B)
    val Raised = Color(0xFF161214)
    val Raised2 = Color(0xFF211B1E)
    val Hairline = Color(0x14FFFFFF)
    val Text = Color(0xFFF5ECE4)
    val Muted = Color(0xFFA3979A)
    val Ember = Color(0xFFFF6A3D)
    val Danger = Color(0xFFFF5A5F)
}

/** [core] is the hot centre, [edge] the colour it falls off to. */
data class AuraColors(val core: Color, val edge: Color)

val Aura.colors: AuraColors
    get() = when (this) {
        Aura.EMBER -> AuraColors(Color(0xFFFFB27A), Color(0xFFFF4D2E))
        Aura.ROSE -> AuraColors(Color(0xFFFFB3C1), Color(0xFFFF2E63))
        Aura.GOLD -> AuraColors(Color(0xFFFFE6A3), Color(0xFFE39A1F))
        Aura.JADE -> AuraColors(Color(0xFFB6F5D3), Color(0xFF12A376))
        Aura.OCEAN -> AuraColors(Color(0xFFA9DCFF), Color(0xFF2468E8))
        Aura.ORCHID -> AuraColors(Color(0xFFF0B8FF), Color(0xFFA535C9))
        Aura.ICE -> AuraColors(Color(0xFFFFFFFF), Color(0xFF7FA9BD))
        Aura.LIME -> AuraColors(Color(0xFFEFFFB0), Color(0xFF86B81B))
    }

val Serif = FontFamily(
    Font(R.font.instrument_serif),
    Font(R.font.instrument_serif_italic, style = FontStyle.Italic),
)
val Sans = FontFamily(
    Font(R.font.instrument_sans_regular, FontWeight.Normal),
    Font(R.font.instrument_sans_medium, FontWeight.Medium),
    Font(R.font.instrument_sans_semibold, FontWeight.SemiBold),
)

private val type = Typography(
    displayLarge = TextStyle(fontFamily = Serif, fontSize = 64.sp, lineHeight = 62.sp, letterSpacing = (-1.2).sp),
    displayMedium = TextStyle(fontFamily = Serif, fontSize = 46.sp, lineHeight = 46.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontFamily = Serif, fontSize = 34.sp, lineHeight = 36.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontFamily = Serif, fontSize = 26.sp, lineHeight = 30.sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontSize = 12.5.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 17.sp),
)

private val scheme = darkColorScheme(
    primary = GuardColors.Ember,
    onPrimary = GuardColors.Ink,
    background = GuardColors.Ink,
    onBackground = GuardColors.Text,
    surface = GuardColors.Ink,
    onSurface = GuardColors.Text,
    surfaceVariant = GuardColors.Raised,
    onSurfaceVariant = GuardColors.Muted,
    surfaceContainer = GuardColors.Raised,
    surfaceContainerHigh = GuardColors.Raised2,
    outline = GuardColors.Hairline,
    error = GuardColors.Danger,
)

/** True when the user turned system animations off; ambient motion must then hold still. */
val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun GuardTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val reduced = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    CompositionLocalProvider(LocalReducedMotion provides reduced) {
        MaterialTheme(
            colorScheme = scheme,
            typography = type,
            shapes = Shapes(
                small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(20.dp),
                large = RoundedCornerShape(28.dp),
            ),
            content = content,
        )
    }
}
