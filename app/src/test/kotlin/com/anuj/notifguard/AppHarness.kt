package com.anuj.notifguard

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.anuj.notifguard.ui.NotifGuardApp
import com.anuj.notifguard.ui.theme.GuardTheme
import com.anuj.notifguard.ui.theme.LocalReducedMotion

const val PHONE = "w411dp-h891dp-420dpi"

fun ComposeContentTestRule.launch(graph: FakeGraph, vault: FakeVault = FakeVault(), fontScale: Float? = null) {
    setContent {
        GuardTheme {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalReducedMotion provides true,
                LocalDensity provides Density(density.density, fontScale ?: density.fontScale),
            ) { NotifGuardApp(graph, vault) }
        }
    }
    waitForIdle()
}

fun ComposeContentTestRule.tap(text: String, scroll: Boolean = false) {
    onNodeWithText(text).apply { if (scroll) performScrollTo() }.performClick()
    waitForIdle()
}

fun ComposeContentTestRule.tapLabel(label: String, scroll: Boolean = false) {
    onNodeWithContentDescription(label).apply { if (scroll) performScrollTo() }.performClick()
    waitForIdle()
}

fun ComposeContentTestRule.shot(name: String) {
    waitForIdle()
    onRoot().saveScreenshot(name)
}
