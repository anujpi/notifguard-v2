package com.anuj.notifguard.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.MotionDurationScale
import com.anuj.notifguard.ui.theme.LocalReducedMotion

/**
 * Banners play at their own pace, whatever the phone's animation speed. Power saving and "Reduce animations" set that to
 * 0, and then every banner came as the same plain plate: how somebody's banner arrives is what he picked to tell them by.
 */
internal object OwnPace : MotionDurationScale {
    override val scaleFactor get() = 1f
}

/** The other half of it: nothing inside takes the shorter way of a phone with its animations off. */
@Composable
internal fun AlwaysMoving(content: @Composable () -> Unit) = CompositionLocalProvider(LocalReducedMotion provides false, content = content)
