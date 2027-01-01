package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.Chat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Answering from here, being off for a while, and letting somebody out of the Quiet box. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class AnswerTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val graph = Demo.graph()
    private val rahul = Chat(1, AppNames.WHATSAPP, null)
    private val college = Chat(3, AppNames.WHATSAPP, "College Gang 🎓")
    private val priya = Chat(4, AppNames.WHATSAPP, null)
    private fun contact(name: String) = graph.repository.contacts.value.first { it.name == name }

    @Test fun `a new message on Home can be answered, and the answer stands in its place`() {
        graph.answerable.value = setOf(rahul, college)
        compose.launch(graph)
        compose.shot("home-11-reply")
        compose.tapLabel("Reply to Rahul")
        compose.onNodeWithText("Send").assertIsNotEnabled()
        compose.field("Your reply").performTextInput("on my way, keep it")
        compose.waitForIdle()
        compose.shot("home-12-reply-sheet")
        compose.tap("Send")
        assertEquals(listOf(rahul to "on my way, keep it"), graph.replied)
        compose.onNodeWithText("You: on my way, keep it").assertIsDisplayed()
        compose.onNodeWithContentDescription("Reply to Rahul").assertDoesNotExist()
        assertTrue(graph.repository.stored.value.filter { it.contactId == 1L }.all { it.read })
        compose.shot("home-13-replied")
    }

    @Test fun `without an answer from the app there is nothing to offer`() {
        compose.launch(graph)
        compose.onNodeWithContentDescription("Reply to Rahul").assertDoesNotExist()
    }

    @Test fun `what could not be sent is still there, and says so`() {
        graph.answerable.value = setOf(rahul)
        graph.takes = false
        compose.launch(graph)
        compose.tapLabel("Reply to Rahul")
        compose.field("Your reply").performTextInput("on my way")
        compose.tap("Send")
        compose.onNodeWithText("It wasn't sent. Open the chat to reply there.").assertIsDisplayed()
        compose.onNodeWithText("on my way").assertIsDisplayed()
        assertFalse(graph.repository.stored.value.any { it.mine })
    }

    @Test fun `the inbox answers a group as the group`() {
        graph.answerable.value = setOf(rahul, college)
        compose.launch(graph)
        compose.tapLabel("Inbox tab")
        compose.shot("inbox-6-reply")
        compose.tapLabel("Reply to College Gang 🎓")
        compose.field("Your reply").performTextInput("thanks")
        compose.tap("Send")
        assertEquals(listOf(college to "thanks"), graph.replied)
        // Only the last word of a chat has one.
        compose.onAllNodesWithText("Reply").fetchSemanticsNodes().let { assertEquals(1, it.size) }
    }

    @Test fun `in the vault an answer stays with the chat it was begun in`() {
        graph.answerable.value = setOf(priya)
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        compose.shot("vault-7-reply")
        compose.field("Reply to ${Demo.PRIVATE_NAME}").performTextInput("calling in 5")
        val group = Chat(4, AppNames.WHATSAPP, "Cousins")
        compose.runOnUiThread {
            graph.repository.stored.value += Demo.messages.first { it.contactId == 4L }.copy(id = 99, groupName = "Cousins", time = System.currentTimeMillis())
            graph.answerable.value += group
        }
        compose.waitForIdle()
        compose.tap("Send")
        assertEquals(listOf(priya to "calling in 5"), graph.replied)
        assertEquals(Box.VAULT, graph.repository.stored.value.single { it.mine }.box)
        compose.onNodeWithText("You: calling in 5").assertIsDisplayed()
        // And the next one goes there too, though somebody has written in the group since.
        compose.field("Reply to ${Demo.PRIVATE_NAME}").assertIsDisplayed()
        compose.shot("vault-8-replied")
    }

    private fun unplugRahul() {
        val row = compose.onNodeWithContentDescription("Edit Rahul").fetchSemanticsNode().boundsInRoot
        val d = compose.density.density
        compose.onRoot().performTouchInput {
            down(Offset(row.right - 77 * d, row.top + 30 * d))
            repeat(8) { moveBy(Offset(4 * d, 0f), 16) }
            repeat(8) { moveBy(Offset(-8 * d, 9 * d), 16) }
            up()
        }
        compose.waitForIdle()
    }

    @Test fun `somebody unplugged can come back by themselves`() {
        compose.launch(graph)
        unplugRahul()
        assertFalse(contact("Rahul").enabled)
        compose.shot("home-14-unplugged")
        compose.tap("For 1 hour")
        val left = contact("Rahul").backAt!! - System.currentTimeMillis()
        assertTrue("$left", left in 3_500_000..3_600_000)
        compose.onNodeWithText("Switched off until ", substring = true).assertIsDisplayed()
        compose.shot("home-15-for-an-hour")
        compose.tap("Keep off")
        assertNull(contact("Rahul").backAt)
        assertFalse(contact("Rahul").enabled)
    }

    @Test fun `the guard can be off for a while`() {
        compose.launch(graph)
        compose.runOnUiThread { graph.repository.settings.value = graph.repository.settings.value.guard(false) }
        compose.waitForIdle()
        compose.shot("home-16-guard-off")
        compose.tap("Until 7 am")
        assertTrue(graph.repository.settings.value.guardBackAt!! > System.currentTimeMillis())
        compose.shot("home-17-guard-until")
    }

    @Test fun `whoever waits in the Quiet box can be let out of it`() {
        graph.repository.settings.value = graph.repository.settings.value.copy(othersMode = OthersMode.TUCK_AWAY)
        compose.launch(graph)
        compose.tapLabel("Inbox tab")
        compose.tap("Quiet box")
        compose.tap("WhatsApp")
        // A chat that never came from a person or group he could link has no button.
        compose.tap("Hostel B Wing")
        compose.shot("quiet-14-let")
        compose.tap("Let this group reach you", scroll = true)
        compose.onAllNodesWithText("Hostel B Wing").fetchSemanticsNodes().let { assertEquals("name and chat", 2, it.size) }
        compose.shot("editor-12-from-the-box")
        compose.tap("Save")
        val saved = contact("Hostel B Wing")
        assertEquals(ContactKind.GROUP, saved.kind)
        assertEquals(Demo.seen.first { it.displayName == "Hostel B Wing" }.handles, saved.handles)
        compose.onNodeWithText("This group can reach you now").assertExists()
    }
}
