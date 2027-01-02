package com.anuj.notifguard

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.SeenSender
import com.anuj.notifguard.data.StoredMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A picked person on a new chat: linked from the Quiet box or from their row on Home, and what says there is something new. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class LinkChatTest {
    @get:Rule val compose = createComposeRule()

    private val rahulS = SeenSender(
        9, AppNames.WHATSAPP, "Rahul S", false,
        listOf(Handle(AppNames.WHATSAPP, HandleType.SHORTCUT_ID, "919999900000@s.whatsapp.net"), Handle(AppNames.WHATSAPP, HandleType.NAME, "Rahul S")),
        System.currentTimeMillis(),
    )
    private val rahul = Contact(1, "Rahul", handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Rahul Sharma")))

    private fun held(id: Long, sender: String, read: Boolean = true, app: String = AppNames.WHATSAPP, minutes: Int = id.toInt()) =
        StoredMessage(id, Box.QUIET, null, app, null, sender, "hello $id", System.currentTimeMillis() - minutes * 60_000L, read, "q-$id")

    private fun graph(vararg contacts: Contact = arrayOf(rahul), sender: SeenSender = rahulS) = FakeGraph().apply {
        repository.settings.value = repository.settings.value.copy(othersMode = OthersMode.TUCK_AWAY)
        repository.contacts.value = contacts.toList()
        repository.stored.value = listOf(held(1, sender.displayName))
        repository.seen.value = listOf(sender)
    }

    private val FakeGraph.people get() = repository.contacts.value

    private fun openBox(graph: FakeGraph) {
        compose.launch(graph)
        compose.tapLabel("Inbox tab")
        compose.tap("Quiet box")
        compose.tap("WhatsApp")
    }

    @Test fun `an open card lets a chat through at once, with no editor, and takes it back`() {
        val graph = graph(Contact(2, "Aman"))
        openBox(graph)
        compose.tap("Let them reach you", scroll = true)
        val made = graph.people.single { it.name == "Rahul S" }
        assertEquals(rahulS.handles, made.handles)
        compose.onNodeWithText("Save").assertDoesNotExist()
        compose.onNodeWithText("They can reach you now").assertExists()
        compose.tap("Undo", scroll = true)
        assertEquals(listOf("Aman"), graph.people.map { it.name })
        compose.onNodeWithText("Let them reach you").assertExists()
    }

    @Test fun `it is linked to somebody picked instead of making a second one`() {
        val graph = graph(rahul.copy(name = "Rohit"), Contact(3, "Gang", ContactKind.GROUP))
        openBox(graph)
        compose.tap("It's someone I picked", scroll = true)
        compose.onNodeWithText("Gang").assertDoesNotExist()
        compose.tap("Rohit", scroll = true)
        assertEquals(2, graph.people.size)
        assertEquals(rahul.handles + rahulS.handles, graph.people.first { it.id == 1L }.handles)
        compose.onNodeWithText("Rohit can reach you now").assertExists()
        compose.tap("Undo", scroll = true)
        assertEquals(rahul.handles, graph.people.first { it.id == 1L }.handles)
    }

    @Test fun `a name like a picked person's is asked about outright`() {
        val graph = graph(rahul.copy(enabled = false))
        openBox(graph)
        compose.onNodeWithText("Is this Rahul?").assertExists()
        compose.shot("quiet-15-is-this")
        compose.tap("Yes", scroll = true)
        val now = graph.people.single()
        assertEquals(rahul.handles + rahulS.handles, now.handles)
        assertTrue(now.enabled)
        compose.tap("Undo", scroll = true)
        assertFalse(graph.people.single().enabled)
    }

    @Test fun `nobody private is asked about or listed, and their chat is as it was`() {
        val graph = graph(Demo.private, sender = rahulS.copy(displayName = "Priya", handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Priya"))))
        openBox(graph)
        compose.onNodeWithText("Is this", substring = true).assertDoesNotExist()
        compose.onNodeWithText("It's someone I picked").assertDoesNotExist()
        graph.repository.seen.value = graph.repository.seen.value.map { it.copy(handles = Demo.private.handles) }
        compose.waitForIdle()
        // Only once the chat is open, as before.
        compose.tap("Priya")
        compose.onNodeWithText("Let them reach you").assertDoesNotExist()
        compose.tap("Priya")
        compose.tap("Let them reach you", scroll = true)
        // The editor, as before: nothing is saved from the box.
        compose.onNodeWithText("Save").assertExists()
        assertEquals(1, graph.people.size)
    }

    private fun says(text: String) = SemanticsMatcher("says $text") { it.config.getOrNull(SemanticsProperties.StateDescription) == text }

    @Test fun `Home says who has never been heard from, and asks about a chat like theirs`() {
        val graph = graph()
        compose.launch(graph)
        compose.onNodeWithContentDescription("Edit Rahul").assert(says("Not heard from yet"))
        compose.onNodeWithText("Is \"Rahul S\" in the Quiet box Rahul?").assertIsDisplayed()
        compose.shot("home-13-unheard")
        compose.tap("Yes")
        assertEquals(rahul.handles + rahulS.handles, graph.people.single().handles)
        compose.onNodeWithText("Rahul can reach you now").assertExists()
        compose.onNodeWithContentDescription("Edit Rahul").assert(says("No messages yet"))
        compose.tap("Undo")
        assertEquals(rahul.handles, graph.people.single().handles)
    }

    @Test fun `no stays no, and keeps no name`() {
        val graph = graph()
        compose.launch(graph)
        compose.tap("No")
        compose.onNodeWithText("Is \"Rahul S\"", substring = true).assertDoesNotExist()
        assertEquals(setOf("1:9"), graph.repository.settings.value.notThem)
        compose.tapLabel("Inbox tab")
        compose.tap("Quiet box")
        compose.tap("WhatsApp")
        compose.onNodeWithText("Is this Rahul?").assertDoesNotExist()
    }

    @Test fun `somebody whose chat has written is heard from`() {
        val graph = graph(sender = rahulS.copy(displayName = "Rahul Sharma", handles = rahul.handles))
        compose.launch(graph)
        compose.onNodeWithContentDescription("Edit Rahul").assert(says("No messages yet"))
    }

    @Test fun `the box says what is new, puts it first, and marks it until he leaves`() {
        val graph = graph()
        graph.repository.stored.value = List(5) { held(it + 1L, "Vivek") } +
            List(3) { held(it + 10L, "Nikhil", read = false, app = AppNames.INSTAGRAM, minutes = 100 + it) }
        compose.launch(graph)
        compose.onNodeWithContentDescription("Quiet box, 3 new messages").assertIsDisplayed()
        compose.tapLabel("Quiet box, 3 new messages")
        assertTrue(graph.repository.stored.value.all { it.read })
        compose.onNodeWithText("3 new, 8 held").assertIsDisplayed()
        compose.onNodeWithContentDescription("3 new messages", useUnmergedTree = true).assertExists()
        val tops = listOf("Instagram", "WhatsApp").map { compose.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.top }
        assertTrue("$tops", tops[0] < tops[1])
        compose.shot("quiet-16-new")
        compose.tapLabel("Back")
        compose.onNodeWithContentDescription("Quiet box, nothing new").assertIsDisplayed()
        compose.tapLabel("Quiet box, nothing new")
        compose.onNodeWithText("8 messages held back").assertIsDisplayed()
    }
}
