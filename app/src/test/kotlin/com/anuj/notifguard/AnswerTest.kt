package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.Chat
import com.anuj.notifguard.overlay.PrivateAnimationPreview
import com.anuj.notifguard.ui.NotifGuardApp
import com.anuj.notifguard.ui.theme.GuardTheme
import com.anuj.notifguard.ui.theme.LocalReducedMotion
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
    private val rahul = Chat(1, AppNames.WHATSAPP, null, "key-1")
    private val college = Chat(3, AppNames.WHATSAPP, "College Gang 🎓", "key-2")
    private val priya = Chat(4, AppNames.WHATSAPP, null, "key-22")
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
        val group = Chat(4, AppNames.WHATSAPP, "Cousins", "key-99")
        compose.onNodeWithText("To ${Demo.PRIVATE_NAME} in WhatsApp").assertIsDisplayed()
        compose.runOnUiThread {
            graph.repository.stored.value += Demo.messages.first { it.contactId == 4L }.copy(id = 99, notificationKey = "key-99", groupName = "Cousins", time = System.currentTimeMillis())
            graph.answerable.value += group
        }
        compose.waitForIdle()
        // They wrote in a group before he typed a letter: it still goes to them alone, and says so while he types.
        compose.field("Your reply").performTextInput("calling in 5")
        compose.onNodeWithText("To ${Demo.PRIVATE_NAME} in WhatsApp").assertIsDisplayed()
        compose.tap("Send")
        assertEquals(listOf(priya to "calling in 5"), graph.replied)
        assertEquals(Box.VAULT, graph.repository.stored.value.single { it.mine }.box)
        compose.onNodeWithText("You: calling in 5").assertIsDisplayed()
        compose.shot("vault-8-replied")
        // Only his own tap sends the next one to the group, and words begun before don't go along.
        compose.field("Your reply").performTextInput("for you only")
        compose.onNode(androidx.compose.ui.test.hasText("Cousins") and androidx.compose.ui.test.isSelectable()).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("To Cousins, a group in WhatsApp").assertIsDisplayed()
        compose.onNodeWithText("for you only").assertDoesNotExist()
        compose.shot("vault-9-to-the-group")
    }

    private fun writes(id: Long, key: String, group: String?) {
        graph.repository.stored.value += Demo.messages.first { it.contactId == 4L }.copy(id = id, notificationKey = key, groupName = group, time = System.currentTimeMillis())
    }

    @Test fun `what he is typing in the vault stays when they write again`() {
        graph.answerable.value = setOf(priya)
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        compose.field("Your reply").performTextInput("calling in 5")
        compose.runOnUiThread { writes(98, "key-22", null) }
        compose.waitForIdle()
        compose.onNodeWithText("calling in 5").assertIsDisplayed()
        compose.tap("Send")
        assertEquals(listOf(priya to "calling in 5"), graph.replied)
    }

    @Test fun `a group gives way to the chat with just them until he touches the field`() {
        val group = Chat(4, AppNames.WHATSAPP, "Cousins", "key-99")
        graph.answerable.value = setOf(group)
        writes(99, "key-99", "Cousins")
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        compose.onNodeWithText("To Cousins, a group in WhatsApp").assertIsDisplayed()
        compose.runOnUiThread { graph.answerable.value = setOf(group, priya) }
        compose.waitForIdle()
        compose.onNodeWithText("To ${Demo.PRIVATE_NAME} in WhatsApp").assertIsDisplayed()
    }

    @Test fun `what could not be sent in the vault stays, and never turns to a group`() {
        val group = Chat(4, AppNames.WHATSAPP, "Cousins", "key-99")
        graph.answerable.value = setOf(priya)
        graph.takes = false
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        for (others in listOf(false, true)) {
            if (others) compose.runOnUiThread {
                writes(99, "key-99", "Cousins")
                graph.answerable.value = setOf(priya, group)
            }
            compose.waitForIdle()
            if (!others) compose.field("Your reply").performTextInput("for you only")
            compose.tap("Send")
            compose.onNodeWithText("It wasn't sent. Open the chat to reply there.").assertIsDisplayed()
            compose.onNodeWithText("for you only").assertIsDisplayed()
            compose.onNodeWithText("To ${Demo.PRIVATE_NAME} in WhatsApp").assertIsDisplayed()
            compose.onNodeWithText("Send").assertIsNotEnabled()
        }
        compose.shot("vault-10-not-sent")
        assertEquals(emptyList<Pair<Chat, String>>(), graph.replied)
    }

    private fun typed(words: String) = compose.field("Your reply").assertTextContains(words)

    private fun empty() = compose.field("Your reply").assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))

    private fun rahulAgain(id: Long) {
        compose.runOnUiThread {
            graph.repository.stored.value += Demo.messages.first { it.contactId == 1L }.copy(id = id, time = System.currentTimeMillis(), read = false)
        }
        compose.waitForIdle()
    }

    @Test fun `closing the sheet keeps the words, each chat has its own, and sending drops them`() {
        graph.answerable.value = setOf(rahul, college)
        compose.launch(graph)
        compose.tapLabel("Inbox tab")
        compose.tapLabel("Reply to Rahul")
        compose.field("Your reply").performTextInput("for Rahul only")
        compose.tapLabel("Close")
        compose.tapLabel("Reply to College Gang 🎓")
        empty()
        compose.tapLabel("Dismiss")
        rahulAgain(99)
        compose.tapLabel("Reply to Rahul")
        typed("for Rahul only")
        compose.tap("Send")
        assertEquals(listOf(rahul to "for Rahul only"), graph.replied)
        rahulAgain(100)
        compose.tapLabel("Reply to Rahul")
        empty()
    }

    @Test fun `turning the phone keeps the sheet and the words`() {
        graph.answerable.value = setOf(rahul)
        val tester = StateRestorationTester(compose)
        tester.setContent {
            GuardTheme {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    NotifGuardApp(graph, FakeVault()) { style, aura, symbol, modifier -> PrivateAnimationPreview(style, aura, symbol, modifier) }
                }
            }
        }
        compose.waitForIdle()
        compose.tapLabel("Reply to Rahul")
        compose.field("Your reply").performTextInput("on my way")
        tester.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.onNodeWithText("Reply to Rahul").assertIsDisplayed()
        typed("on my way")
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

    @Test fun `whoever is off at night hangs loose until morning, unless plugged in for it`() {
        val hour = java.time.LocalTime.now().hour
        val asleep = Demo.rahul.copy(nightFrom = hour, nightTo = (hour + 2) % 24)
        graph.repository.contacts.value = graph.repository.contacts.value.map { if (it.id == 1L) asleep else it }
        compose.launch(graph)
        compose.onNodeWithText("Switched off until ", substring = true).assertIsDisplayed()
        compose.onNodeWithText("2 chats can reach you").assertIsDisplayed()
        compose.shot("home-18-night")
        assertTrue("nothing is saved for it", contact("Rahul").enabled)
        val node = compose.onNodeWithContentDescription("Edit Rahul").fetchSemanticsNode()
        val plugIn = node.config[androidx.compose.ui.semantics.SemanticsActions.CustomActions].single()
        compose.runOnUiThread { plugIn.action() }
        compose.waitForIdle()
        compose.onNodeWithText("3 chats can reach you").assertIsDisplayed()
        assertEquals(hour, contact("Rahul").nightFrom)
    }

    @Test fun `nights are set on their page`() {
        compose.launch(graph)
        compose.tapLabel("Edit Rahul")
        compose.tap("Off at night", scroll = true)
        compose.tapLabel("From 10 pm", scroll = true)
        compose.shot("editor-13-nights")
        compose.tap("Save")
        assertEquals(22, contact("Rahul").nightFrom)
        assertEquals(7, contact("Rahul").nightTo)
    }

    @Test fun `somebody switched off is switched on from the box, not added twice`() {
        graph.repository.settings.value = graph.repository.settings.value.copy(othersMode = OthersMode.TUCK_AWAY)
        val hostel = Demo.college.copy(id = 9, name = "Hostel", enabled = false, handles = Demo.seen.first { it.displayName == "Hostel B Wing" }.handles)
        graph.repository.contacts.value += hostel
        compose.launch(graph)
        compose.tapLabel("Inbox tab")
        compose.tap("Quiet box")
        compose.tap("WhatsApp")
        compose.tap("Hostel B Wing")
        compose.tap("Switch Hostel back on", scroll = true)
        assertTrue(contact("Hostel").enabled)
        assertEquals(5, graph.repository.contacts.value.size)
    }

    @Test fun `a group named like somebody private says nothing of them in the box`() {
        graph.repository.settings.value = graph.repository.settings.value.copy(othersMode = OthersMode.TUCK_AWAY)
        val handles = Demo.seen.first { it.displayName == "Hostel B Wing" }.handles
        graph.repository.contacts.value = graph.repository.contacts.value.map { if (it.id == 4L) it.copy(enabled = false, handles = it.handles + handles) else it }
        compose.launch(graph)
        compose.tapLabel("Inbox tab")
        compose.tap("Quiet box")
        compose.tap("WhatsApp")
        compose.tap("Hostel B Wing")
        compose.onNodeWithText(Demo.PRIVATE_NAME, substring = true).assertDoesNotExist()
        compose.onNodeWithText("Let this group reach you").assertExists()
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
