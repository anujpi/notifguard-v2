package com.anuj.notifguard.overlay

import androidx.compose.ui.graphics.drawscope.DrawScope
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.ui.theme.AuraColors

fun DrawScope.drawPrivate(style: PrivateStyle, progress: Float, time: Float, stage: Stage, colors: AuraColors) = when (style) {
    PrivateStyle.AFTERGLOW -> drawAfterglow(progress, time, stage, colors)
    PrivateStyle.HEARTBEAT -> drawHeartbeat(progress, time, stage, colors)
    PrivateStyle.STARDUST -> drawStardust(progress, time, stage, colors)
}

val PrivateStyle.durationMillis: Int
    get() = when (this) {
        PrivateStyle.AFTERGLOW -> 2200
        PrivateStyle.HEARTBEAT -> 1700
        PrivateStyle.STARDUST -> 2100
    }
