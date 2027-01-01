package com.anuj.notifguard

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.ui.NotifGuardApp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Home, setup, the Quiet box, Settings and the pages behind it. See AppHarness for the phone these are drawn on. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class HomeScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun scrollTo(text: String) {
        compose.onNodeWithText(text).performScrollTo()
    }

    @Test fun home() {
        compose.launch(Demo.graph())
        compose.shot("home-1-on")
    }

    @Test fun homeOff() {
        val graph = Demo.graph()
        graph.repository.settings.value = GuardSettings(setupDone = true, guardOn = false)
        compose.launch(graph)
        compose.shot("home-3-off")
    }

    @Test fun homeEmpty() {
        compose.launch(FakeGraph())
        compose.shot("home-4-empty")
    }

    @Test fun homeWarning() {
        val graph = Demo.graph()
        graph.access.current = AccessStatus(true, false, true, true)
        compose.launch(graph)
        compose.shot("home-5-warning")
    }

    @Test fun homeLargeText() {
        compose.launch(Demo.graph(), fontScale = 1.5f)
        compose.shot("home-6-large-text")
    }

    @Test fun setup() {
        val graph = Demo.graph()
        graph.repository.settings.value = GuardSettings()
        graph.access.current = AccessStatus(false, false, false, false)
        compose.launch(graph)
        compose.shot("setup-1-welcome")
        compose.tapLabel("Guard")
        compose.shot("setup-1-welcome-on")
        compose.tap("Set it up", scroll = true)
        compose.shot("setup-2-steps")
        scrollTo("Instagram")
        compose.shot("setup-3-steps-bottom")
    }

    @Test fun setupDone() {
        val graph = Demo.graph()
        graph.repository.settings.value = GuardSettings()
        compose.launch(graph)
        compose.tap("Set it up", scroll = true)
        compose.shot("setup-4-granted")
        compose.onRoot().performTouchInput { swipe(center, center.copy(y = center.y - 150.dp.toPx()), 2000) }
        compose.shot("setup-7-granted-scrolled")
    }

    @Test fun quiet() {
        compose.launch(Demo.graph())
        compose.tapLabel("Inbox tab")
        compose.tap("Quiet box")
        compose.shot("quiet-1")
        compose.tap("Hostel B Wing")
        compose.shot("quiet-2-open")
        compose.tap("Clear all")
        compose.shot("quiet-3-confirm")
        compose.tap("Clear")
        compose.shot("quiet-4-empty")
    }

    @Test fun homeWarningBanners() {
        val graph = Demo.graph()
        graph.access.current = AccessStatus(true, true, false, true)
        compose.launch(graph)
        compose.shot("home-5-warning-banners")
    }

    @Test fun homeFull() {
        compose.launch(Demo.full())
        compose.shot("home-7-six")
        compose.onRoot().performTouchInput { swipe(center, center.copy(y = center.y - 260.dp.toPx()), 2000) }
        compose.shot("home-2-scrolled")
        scrollTo("5 messages in the Quiet box")
        compose.shot("home-2-scrolled-end")
    }

    @Test fun homeFullOffLarge() {
        val graph = Demo.full()
        graph.repository.settings.value = GuardSettings(setupDone = true, guardOn = false)
        compose.launch(graph, fontScale = 1.5f)
        compose.shot("home-8-six-off-large")
    }

    @Test fun setupLarge() {
        val graph = Demo.graph()
        graph.repository.settings.value = GuardSettings()
        graph.access.current = AccessStatus(true, true, false, false)
        compose.launch(graph, fontScale = 1.5f)
        compose.shot("setup-5-welcome-large")
        compose.tap("Set it up", scroll = true)
        compose.shot("setup-6-steps-large")
    }

    @Test fun contactsMissing() {
        val graph = Demo.graph()
        graph.access.current = AccessStatus(true, true, true, true, contacts = false)
        compose.launch(graph)
        compose.shot("home-12-contacts")
        compose.tap("Fix")
        compose.shot("setup-7-contacts")
    }

    @Test fun quietLarge() {
        compose.launch(Demo.graph(), fontScale = 1.5f)
        compose.tapLabel("Inbox tab")
        compose.tap("Quiet box")
        compose.shot("quiet-5-large")
    }

    @Test fun settings() {
        compose.launch(Demo.graph())
        compose.tapLabel("Settings tab")
        compose.shot("settings-1")
        scrollTo("Debug log")
        compose.shot("settings-2-bottom")
        compose.tap("Allowed apps", scroll = true)
        compose.shot("settings-3-apps")
        compose.tap("PhonePe")
        compose.tap("WhatsApp")
        // Back and in again: the allowed ones are sorted to the top when the page opens.
        compose.tapLabel("Back")
        compose.tap("Allowed apps", scroll = true)
        compose.shot("settings-6-apps-allowed")
    }

    @Test fun debug() {
        compose.launch(Demo.graph())
        compose.tapLabel("Settings tab")
        compose.tap("Debug log", scroll = true)
        compose.shot("debug-1-list")
        compose.tap("Rahul Sharma")
        compose.shot("debug-2-detail")
    }

    @Test fun settingsLarge() {
        compose.launch(Demo.graph(), fontScale = 1.5f)
        compose.tapLabel("Settings tab")
        compose.shot("settings-4-large")
        compose.tap("Allowed apps", scroll = true)
        compose.shot("settings-5-apps-large")
    }

    @Test fun homeNotYetAllowedLarge() {
        val graph = Demo.graph()
        graph.access.current = AccessStatus(false, false, false, false)
        compose.launch(graph, fontScale = 1.5f)
        compose.shot("home-9-never-allowed-large")
    }

    @Test fun homeOnePersonNoMessages() {
        val graph = FakeGraph()
        graph.repository.contacts.value = listOf(Demo.rahul)
        compose.launch(graph)
        compose.shot("home-10-one-quiet")
    }

    @Config(qualifiers = "w340dp-h740dp-420dpi")
    @Test fun homeNarrow() {
        val graph = Demo.graph()
        compose.show(width = 340f) { NotifGuardApp(graph, FakeVault()) { _, _, _, _ -> } }
        compose.shot("home-11-narrow")
    }

    @Test fun debugLarge() {
        compose.launch(Demo.graph(), fontScale = 1.5f)
        compose.tapLabel("Settings tab")
        compose.tap("Debug log", scroll = true)
        compose.shot("debug-3-large")
    }
}
