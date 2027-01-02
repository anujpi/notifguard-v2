package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.NotifGuardApp
import com.anuj.notifguard.ui.components.Camera
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.theme.GuardTheme
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Quiet box standing on Home's tab bar, and the five people who fit above it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class HomeBoxTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** The plate counts what is unread. */
    private fun unread(messages: List<StoredMessage>) = messages.map { if (it.box == Box.QUIET) it.copy(read = false) else it }

    private fun open(graph: FakeGraph, fontScale: Float? = null) =
        run {
            graph.repository.stored.value = unread(graph.repository.stored.value)
            compose.show(fontScale, width = 411f) { NotifGuardApp(graph, FakeVault()) { _, _, _, _ -> } }
        }

    private fun front(says: String) = compose.onNodeWithContentDescription(says)

    private fun quiet(id: Long, contact: Long?, sender: String) =
        StoredMessage(id, Box.QUIET, contact, "com.whatsapp", null, sender, "hello", System.currentTimeMillis() - id * 1000, false, "q-$id")

    private fun five(): FakeGraph {
        val graph = Demo.graph()
        val people = listOf("Rahul", "Aman", "Dev", "Kiran", "Meera").mapIndexed { i, name ->
            Demo.aman.copy(id = i + 1L, name = name, symbol = null, aura = com.anuj.notifguard.core.Aura.entries[(i * 3) % 8])
        }
        graph.repository.contacts.value = people
        graph.repository.stored.value = people.mapIndexed { i, c ->
            StoredMessage(
                i + 1L, Box.INBOX, c.id, "com.whatsapp", null, c.name,
                "the hall ticket is on the portal now, download it before the site goes down again $i",
                System.currentTimeMillis() - (i + 1) * 600_000L, i > 1, "key-$i",
            )
        } + Demo.messages.filter { it.box == Box.QUIET }
        return graph
    }

    @Test fun `the front is there without scrolling, and opens the Quiet box`() {
        open(Demo.graph())
        front("Quiet box, 5 new messages").assertIsDisplayed()
        compose.shot("home-box-three")
        compose.tapLabel("Quiet box, 5 new messages")
        compose.onNodeWithText("Clear all").assertExists()
        front("Quiet box, 5 new messages").assertDoesNotExist()
    }

    @Test fun `with six it is there too`() {
        open(Demo.full())
        front("Quiet box, 5 new messages").assertIsDisplayed()
    }

    @Test fun `a private person's rows are not counted, switched off or not`() {
        val held = listOf(quiet(30, Demo.private.id, Demo.PRIVATE_NAME), quiet(31, Demo.private.id, Demo.PRIVATE_NAME))
        val graph = Demo.graph()
        graph.repository.stored.value = unread(Demo.messages + held)
        open(graph)
        front("Quiet box, 5 new messages").assertIsDisplayed()
        graph.repository.contacts.value = graph.repository.contacts.value.map { if (it.id == Demo.private.id) it.copy(enabled = false) else it }
        compose.waitForIdle()
        front("Quiet box, 5 new messages").assertIsDisplayed()
        // The same as when there is no such person and nothing of theirs.
        graph.repository.contacts.value = listOf(Demo.rahul, Demo.aman, Demo.college)
        graph.repository.stored.value = unread(Demo.messages)
        compose.waitForIdle()
        front("Quiet box, 5 new messages").assertIsDisplayed()
    }

    @Test fun `one message, many, and none`() {
        val graph = Demo.graph()
        graph.repository.stored.value = listOf(quiet(1, null, "Vivek"))
        open(graph)
        front("Quiet box, 1 new message").assertIsDisplayed()
        graph.repository.stored.value = List(1200) { quiet(it + 1L, null, "Vivek") }
        compose.waitForIdle()
        front("Quiet box, 1200 new messages").assertIsDisplayed()
        compose.onNodeWithText("999+", useUnmergedTree = true).assertExists()
        graph.repository.stored.value = emptyList()
        compose.waitForIdle()
        front("Quiet box, nothing new").assertIsDisplayed()
        compose.onNodeWithText("0", useUnmergedTree = true).assertDoesNotExist()
        compose.shot("home-box-empty")
    }

    @Test fun `it stays when the guard is off`() {
        val graph = Demo.graph()
        graph.repository.settings.value = GuardSettings(setupDone = true, guardOn = false)
        open(graph)
        front("Quiet box, 5 new messages").assertIsDisplayed()
    }

    @Test fun `two unread and three read fit above it`() {
        // As it is from his first pull on; the hint line before that takes a line more.
        val graph = five()
        graph.repository.settings.value = GuardSettings(setupDone = true, pulledOne = true)
        open(graph)
        val top = front("Quiet box, 5 new messages").getUnclippedBoundsInRoot().top
        val last = compose.onNodeWithText("before the site goes down again 4", substring = true).getUnclippedBoundsInRoot().bottom
        compose.shot("home-box-five")
        assertTrue("$last is below $top", last <= top)
    }

    @Test fun `five at large text`() {
        open(five(), fontScale = 1.5f)
        front("Quiet box, 5 new messages").assertIsDisplayed()
        compose.shot("home-box-five-large")
    }

    @Config(qualifiers = "w891dp-h411dp-land-420dpi")
    @Test fun `on its side the front is the last thing in the scroll`() {
        val graph = Demo.graph().also { it.repository.stored.value = unread(it.repository.stored.value) }
        compose.show(width = 891f) { NotifGuardApp(graph, FakeVault()) { _, _, _, _ -> } }
        val inScroll = compose.onNode(hasContentDescription("Quiet box, 5 new messages") and hasAnyAncestor(hasScrollAction()))
        inScroll.assertExists()
        inScroll.performScrollTo().assertIsDisplayed()
        // On to the very end, where the air under it keeps it clear of the fade.
        compose.onNode(hasScrollAction()).performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.shot("home-box-land")
    }

    @Test fun `halfway into not guarding the cord is on its way back`() {
        val graph = Demo.graph()
        compose.setContent {
            GuardTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides false,
                    LocalCamera provides Camera((411 / 2f).dp, 17.dp, true),
                    LocalDensity provides Density(LocalDensity.current.density, 1f),
                ) { NotifGuardApp(graph, FakeVault()) { _, _, _, _ -> } }
            }
        }
        compose.waitForIdle()
        compose.applyInsets()
        compose.mainClock.autoAdvance = false
        graph.repository.settings.value = GuardSettings(setupDone = true, guardOn = false)
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(225)
        compose.shot("home-box-crowding")
    }
}
