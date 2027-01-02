package com.anuj.notifguard

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.StoredMessage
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

    /** The apps that go with everyone else are one row until it is opened. */
    private fun openRest() {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Every other app"))
        compose.tap("Every other app")
    }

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
        compose.tap("Allow access")
        compose.shot("setup-8-refused")
        scrollTo("Pick who can reach you")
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
        compose.tap("WhatsApp")
        compose.shot("quiet-2-open")
        compose.tap("Clear all")
        compose.shot("quiet-3-undo")
        compose.mainClock.advanceTimeBy(6_000)
        compose.waitForIdle()
        compose.shot("quiet-4-empty")
    }

    /** Nine apps, one of them with a very long day, a group that won't stop and Hindi. */
    @Test fun quietStress() {
        val graph = Demo.graph()
        val apps = listOf(
            AppNames.WHATSAPP, AppNames.INSTAGRAM, "in.swiggy.android", "com.phonepe.app", "com.ubercab", AppNames.GMAIL,
            AppNames.SAMSUNG_DIALER, "org.telegram.messenger", "com.linkedin.android",
        )
        val now = System.currentTimeMillis()
        var id = 0L
        fun quiet(app: String, sender: String, text: String, minutes: Int, group: String? = null) =
            StoredMessage(++id, Box.QUIET, null, app, group, sender, text, now - minutes * 60_000L, true, "key-$id")
        val day = List(214) { i ->
            when {
                i < 175 -> quiet(apps[0], "Nikhil", "forwarded as received, part ${175 - i}", 2 + i, Demo.names[1])
                else -> quiet(apps[0], "Sender $i", "message number $i", 2 + i, "Group number ${i - 175}")
            }
        }
        graph.repository.stored.value = day + listOf(
            quiet(apps[1], "अनुष्का शर्मा", "कल सुबह नौ बजे लाइब्रेरी के बाहर मिलना, नोट्स लेकर आना", 300),
            quiet(apps[2], "Swiggy", "Flat 50% off till midnight. Your cart misses you.", 320),
            quiet(apps[3], "PhonePe", "₹240 received from Karan", 340),
            quiet(apps[4], "Uber", "Your ride is 4 minutes away", 360),
            quiet(apps[5], "Placement Cell", "Drive moved to Seminar Hall 2", 380),
            quiet(apps[6], "+91 98765 43210", "Missed call", 400),
            quiet(apps[7], "Venkatanarasimharajuvaripeta Subramaniam", "hi", 420),
            quiet(apps[8], "Sneha Iyer", "viewed your profile", 60 * 26),
        )
        compose.launch(graph)
        compose.tapLabel("Inbox tab")
        compose.tap("Quiet box")
        // Icons load off the main thread; give them a moment so the picture has them.
        Thread.sleep(500)
        compose.waitForIdle()
        compose.shot("quiet-6-stress")
        compose.tap("WhatsApp")
        compose.shot("quiet-7-stress-open")
        compose.tap(Demo.names[1])
        compose.onRoot().performTouchInput { swipe(center, center.copy(y = center.y - 500.dp.toPx()), 2000) }
        compose.shot("quiet-8-stress-scrolled")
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
        scrollTo("Add someone")
        compose.onNodeWithContentDescription("Quiet box, nothing new").assertIsDisplayed()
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
        compose.tap("Move to the Quiet box")
        compose.shot("settings-7-quiet-box")
        compose.tap("Leave in the shade")
        scrollTo("Debug log")
        compose.shot("settings-2-bottom")
        compose.tap("App by app", scroll = true)
        compose.shot("settings-3-apps")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Every other app"))
        compose.shot("settings-11-apps-end")
        compose.scrollToLabel("Search apps")
        compose.tapLabel("Instagram: Quiet box")
        openRest()
        compose.scrollToLabel("PhonePe: Sound")
        compose.tapLabel("PhonePe: Sound")
        compose.scrollToLabel("WhatsApp: Sound")
        compose.tap("WhatsApp")
        // Back and in again: the allowed ones are sorted to the top when the page opens.
        compose.tapLabel("Back")
        compose.tap("App by app", scroll = true)
        compose.shot("settings-6-apps-allowed")
        compose.tap("Instagram")
        compose.shot("settings-9-app-open")
        compose.tap("From the recent chats in Instagram")
        compose.shot("settings-10-app-keep")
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
        compose.tap("Move to the Quiet box", scroll = true)
        compose.shot("settings-8-large-quiet-box")
        compose.tap("App by app", scroll = true)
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
