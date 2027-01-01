package com.anuj.notifguard

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.AppWay
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.data.Box
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class QuietBoxTest {
    @get:Rule val compose = createComposeRule()

    private fun open(graph: FakeGraph) {
        compose.launch(graph)
        compose.tapLabel("Inbox tab")
        compose.tap("Quiet box")
    }

    /** The demo phone with everyone else going into the box, and only one app of them so far if [one]. */
    private fun demo(one: Boolean = false) = Demo.graph().also { graph ->
        graph.repository.settings.value = graph.repository.settings.value.copy(othersMode = OthersMode.TUCK_AWAY)
        if (one) graph.repository.stored.value = graph.repository.stored.value.filter { it.box != Box.QUIET || it.packageName == AppNames.WHATSAPP }
    }

    @Test fun `the page names itself and counts what it holds`() {
        open(demo())
        compose.onNodeWithText("Quiet box").assertIsDisplayed()
        compose.onNodeWithText("5 messages held back").assertIsDisplayed()
    }

    @Test fun `an app can be sent to the shade from its open card, and keeps what is held`() {
        val graph = demo()
        open(graph)
        val held = graph.repository.stored.value.count { it.box == Box.QUIET }
        compose.onNodeWithText("Move WhatsApp to the shade").assertDoesNotExist()
        compose.tap("WhatsApp")
        compose.onNodeWithText("Move WhatsApp to the shade").assertHeightIsAtLeast(48.dp)
        compose.tap("Move WhatsApp to the shade", scroll = true)
        assertEquals(AppWay.SHADE, graph.repository.settings.value.way(AppNames.WHATSAPP))
        compose.onNodeWithText("WhatsApp now goes to the shade").assertIsDisplayed()
        compose.onNodeWithText("Move WhatsApp to the shade").assertDoesNotExist()
        assertEquals(held, graph.repository.stored.value.count { it.box == Box.QUIET })
    }

    @Test fun `an app that already goes elsewhere has nothing to offer`() {
        val graph = demo()
        graph.repository.settings.value = graph.repository.settings.value.with(AppNames.WHATSAPP, AppWay.SHADE)
        open(graph)
        compose.tap("WhatsApp")
        compose.onNodeWithText("shade", substring = true).assertDoesNotExist()
    }

    @Test fun `one app in the box`() {
        open(demo(one = true))
        compose.shot("quiet-9-one")
    }

    @Test fun `the foot of an open card`() {
        open(demo(one = true))
        compose.tap("WhatsApp")
        compose.shot("quiet-10-one-open")
        compose.tap("Move WhatsApp to the shade", scroll = true)
        compose.shot("quiet-11-moved")
    }

    @Test fun `twelve apps scroll down to the front of the box`() {
        val graph = demo()
        val one = graph.repository.stored.value.first { it.box == Box.QUIET }
        graph.repository.stored.value = List(12) {
            one.copy(id = it + 1L, packageName = "com.example.notifications_and_offers_$it", time = one.time - it * 60_000L)
        }
        compose.launch(graph, fontScale = 1.5f)
        compose.tapLabel("Inbox tab")
        compose.tap("Quiet box")
        repeat(6) { compose.onRoot().performTouchInput { swipeUp() } }
        compose.waitForIdle()
        compose.shot("quiet-13-twelve-end")
    }

    @Config(qualifiers = "w832dp-h384dp-land-450dpi")
    @Test fun `on its side`() {
        open(demo())
        compose.shot("quiet-12-landscape")
    }
}
