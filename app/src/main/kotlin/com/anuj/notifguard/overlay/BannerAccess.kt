package com.anuj.notifguard.overlay

import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/** Never shorter than the time given; longer for someone who has told the phone they need longer to read or reach things. */
@Composable
internal fun rememberEnough(): (Long) -> Long {
    val accessibility = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    return remember(accessibility) {
        { millis: Long ->
            accessibility.getRecommendedTimeoutMillis(
                millis.toInt(), AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS,
            ).toLong()
        }
    }
}

/** Says a banner aloud once as it arrives: its window takes no focus, so a screen reader would not know it is there. */
@Composable
internal fun Announce(entry: BannerQueue.Entry) {
    val view = LocalView.current
    LaunchedEffect(entry.id) { view.announce(entry.banner) }
}

/** For a private person only that there is one: never who, never what. */
private fun Banner.spoken() = when (this) {
    is Banner.Person -> "${contact.name}, $text"
    is Banner.Group -> "$groupName, $senderName: $text"
    is Banner.Private -> "Private message"
}

// Deprecated from Android 16, but a live region only speaks of changes, and this is an arrival.
@Suppress("DEPRECATION")
private fun View.announce(banner: Banner) {
    if (!context.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled) return
    // The rehearsal is drawn where nobody sees it, and must not be heard either.
    val hidden = generateSequence(this) { it.parent as? View }
        .any { it.importantForAccessibility == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
    if (!hidden) announceForAccessibility(banner.spoken())
}
