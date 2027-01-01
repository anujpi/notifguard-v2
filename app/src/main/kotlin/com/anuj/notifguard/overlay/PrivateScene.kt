package com.anuj.notifguard.overlay

import android.content.Context
import android.hardware.input.InputManager
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.ui.theme.CordColors

/** One frame of a private animation, from [progress] alone; 1 is how it stays. */
fun DrawScope.drawPrivate(style: PrivateStyle, progress: Float, stage: Stage, colors: CordColors) = when (style) {
    PrivateStyle.AFTERGLOW -> drawPlugIn(progress, stage, colors)
    PrivateStyle.HEARTBEAT -> drawWind(progress, stage, colors)
    PrivateStyle.STARDUST -> drawDraw(progress, stage, colors)
    PrivateStyle.MARBLE -> drawLoneMarble(progress * style.durationMillis, stage, colors)
    PrivateStyle.CAT -> drawLoneCat(progress * style.durationMillis, stage, colors)
    PrivateStyle.SLOTH -> drawLoneSloth(progress * style.durationMillis, stage, colors)
}

val PrivateStyle.durationMillis: Int
    get() = when (this) {
        PrivateStyle.AFTERGLOW -> 1500
        PrivateStyle.HEARTBEAT -> WIND_MILLIS
        PrivateStyle.STARDUST -> 1600
        PrivateStyle.MARBLE -> LONE_MARBLE
        PrivateStyle.CAT -> LONE_CAT
        PrivateStyle.SLOTH -> LONE_SLOTH
    }

/** How strongly the system lets the animation show over another app: less than full from Android 12. */
internal fun Context.heldAlpha(): Float =
    if (Build.VERSION.SDK_INT >= 31) getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch else 1f

/** A little lighter, so that held at [alpha] over a dark app it lands near the real colour. */
internal fun CordColors.lit(alpha: Float) = CordColors(lerp(base, Color.White, 1 - alpha))
