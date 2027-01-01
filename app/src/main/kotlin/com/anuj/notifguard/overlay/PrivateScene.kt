package com.anuj.notifguard.overlay

import androidx.compose.ui.graphics.drawscope.DrawScope
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.ui.theme.CordColors

/** One frame of a private animation, from [progress] alone; 1 is how it stays. */
fun DrawScope.drawPrivate(style: PrivateStyle, progress: Float, stage: Stage, colors: CordColors) = when (style) {
    PrivateStyle.AFTERGLOW -> drawPlugIn(progress, stage, colors)
    PrivateStyle.HEARTBEAT -> drawPluck(progress, stage, colors)
    PrivateStyle.STARDUST -> drawDraw(progress, stage, colors)
}

val PrivateStyle.durationMillis: Int
    get() = when (this) {
        PrivateStyle.AFTERGLOW -> 2000
        PrivateStyle.HEARTBEAT -> 1500
        PrivateStyle.STARDUST -> 2200
    }
