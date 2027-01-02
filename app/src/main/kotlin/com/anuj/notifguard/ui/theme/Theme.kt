package com.anuj.notifguard.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anuj.notifguard.R
import com.anuj.notifguard.core.Aura

/**
 * The ground everything is mounted on. Green means the guard is working, yellow means it isn't and
 * everyone gets through. That is the only thing yellow is ever used for.
 */
@Immutable
class Board(
    val ground: Color,
    /** Sunk areas: fields, tracks, the bottom bar. */
    val low: Color,
    /** Outlines that are a control's only edge. 3:1 on [ground]. */
    val line: Color,
    val ink: Color,
    /** Secondary text. 4.5:1 on [ground] and on [low]. */
    val sub: Color,
    /** Text on a plate filled with [ink]. */
    val onInk: Color,
    val isLight: Boolean,
)

val GreenBoard = Board(Color(0xFF0F5141), Color(0xFF0A3D31), Color(0xFF86B5A4), Color(0xFFF4F7F3), Color(0xFFB9D5CA), Color(0xFF151817), false)
val YellowBoard = Board(Color(0xFFFFC81F), Color(0xFFEFB500), Color(0xFF6B5710), Color(0xFF151817), Color(0xFF4A3D08), Color(0xFFF4F7F3), true)

/** The same green much darker: the room for what is private, and for nothing else. */
val VaultBoard = Board(Color(0xFF0B2B25), Color(0xFF061D18), Color(0xFF6E9F8F), Color(0xFFF4F7F3), Color(0xFFA8C9BD), Color(0xFF151817), false)

val LocalBoard = compositionLocalOf { GreenBoard }

/** Sockets, switches, the plate behind anything destructive. */
val Rubber = Color(0xFF151817)
val Steel = Color(0xFFC9CFCC)
val SteelDark = Color(0xFF8F9694)
val Paint = Color(0xFFF1F3F0)

/** A cord is its colour, the same colour in shade, and the light along the top of it. */
@Immutable
class CordColors(val base: Color) {
    val shade = lerp(base, Color.Black, 0.3f)
    val shine = lerp(base, Color.White, 0.5f)
}

/** The cord for anything that isn't a person: a setting, a step, the whole app. */
val WhiteCord = CordColors(Color(0xFFF4F4F0))

/** Everyone who wasn't picked. They have no colour, so nobody's own cord is mistaken for one of them. */
val StrangerCord = CordColors(Color(0xFF41484C))

/** Several people sharing one lane. */
val SharedCord = CordColors(Color(0xFF8FA39B))

private val cords = Aura.entries.associateWith {
    CordColors(
        when (it) {
            Aura.EMBER -> Color(0xFFFF6B4E)
            Aura.ROSE -> Color(0xFFFF8FC0)
            Aura.GOLD -> Color(0xFFFFA63D)
            Aura.JADE -> Color(0xFF56D6A8)
            Aura.OCEAN -> Color(0xFF7CC7FF)
            Aura.ORCHID -> Color(0xFFC3A2FF)
            Aura.ICE -> Color(0xFFE865F5)
            Aura.LIME -> Color(0xFFC6E84F)
        },
    )
}
val Aura.cord: CordColors get() = cords.getValue(this)

/** What the colour is called, for the picker's screen reader label. */
val Aura.label: String
    get() = when (this) {
        Aura.EMBER -> "Red"
        Aura.ROSE -> "Pink"
        Aura.GOLD -> "Orange"
        Aura.JADE -> "Mint"
        Aura.OCEAN -> "Blue"
        Aura.ORCHID -> "Lilac"
        Aura.ICE -> "Purple"
        Aura.LIME -> "Lime"
    }

@OptIn(ExperimentalTextApi::class)
private fun anek(weight: Int, width: Float) = Font(
    R.font.anek,
    FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width)),
)

/** For reading: messages, notes, buttons. */
val Anek = FontFamily(anek(450, 100f), anek(500, 100f), anek(600, 100f), anek(700, 100f))

/** For names and headlines. */
val AnekNarrow = FontFamily(anek(700, 82f))

/** As narrow as the face goes: what a long name drops to before it wraps or is cut. */
val AnekTight = FontFamily(anek(700, 75f))

private const val TABULAR = "tnum"

/**
 * Four sizes, far enough apart that none is taken for another, and one small size for times and the second line of a row.
 * These six styles are all there is; the rest of Material's are left unset on purpose.
 */
private val type = Typography(
    displayMedium = TextStyle(fontFamily = AnekNarrow, fontWeight = FontWeight.Bold, fontSize = 46.sp, lineHeight = 50.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontFamily = AnekNarrow, fontWeight = FontWeight.Bold, fontSize = 31.sp, lineHeight = 36.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontFamily = AnekNarrow, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = Anek, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp),
    bodyLarge = TextStyle(fontFamily = Anek, fontWeight = FontWeight(450), fontSize = 18.sp, lineHeight = 24.sp),
    bodySmall = TextStyle(fontFamily = Anek, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp, fontFeatureSettings = TABULAR),
)

private val scheme = darkColorScheme(
    primary = GreenBoard.ink,
    onPrimary = GreenBoard.onInk,
    background = GreenBoard.ground,
    onBackground = GreenBoard.ink,
    surface = GreenBoard.ground,
    onSurface = GreenBoard.ink,
    surfaceVariant = GreenBoard.low,
    onSurfaceVariant = GreenBoard.sub,
    surfaceContainer = GreenBoard.low,
    surfaceContainerHigh = GreenBoard.low,
    outline = GreenBoard.line,
)

/** True when the user turned system animations off; everything then jumps to where it was going. */
val LocalReducedMotion = staticCompositionLocalOf { false }

/** [spec], or a jump when the user asked for no animation. */
@Composable
fun <T> moving(spec: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> = if (LocalReducedMotion.current) snap() else spec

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
            shapes = Shapes(small = PlateShape, medium = PlateShape, large = RoundedCornerShape(12.dp)),
            content = content,
        )
    }
}

/** Plates and keys are square-ish. Only sockets, plugs and faces are round. */
val PlateShape = RoundedCornerShape(8.dp)

