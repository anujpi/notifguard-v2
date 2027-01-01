package com.anuj.notifguard.overlay

import androidx.compose.ui.graphics.drawscope.DrawScope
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
