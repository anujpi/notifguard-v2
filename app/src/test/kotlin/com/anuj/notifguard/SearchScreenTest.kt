package com.anuj.notifguard

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.ui.NotifGuardApp
import com.anuj.notifguard.overlay.PrivateAnimationPreview
import com.anuj.notifguard.ui.theme.label
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class SearchScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun open(graph: FakeGraph, fontScale: Float? = null) {
        compose.launch(graph, fontScale = fontScale)
        compose.tapLabel("Inbox tab")
        compose.tapLabel("Search messages")
    }

    /** Finding happens off the main thread, which the rule doesn't wait for. */
    private fun await(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun type(query: String) {
        compose.field("Search messages").performTextReplacement(query)
        compose.waitForIdle()
    }

    @Test fun `arrives in the field, finds in the Inbox, and marks nothing`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.tapLabel("Inbox tab")
        // The Inbox reads itself; make them new again.
        graph.repository.stored.value = Demo.messages
        compose.tapLabel("Search messages")
        graph.repository.stored.value = Demo.messages
        compose.field("Search messages").assertIsFocused()
        compose.onNodeWithText("Looks through the Inbox and the Quiet box.").assertIsDisplayed()
        type("lab")
        await("Lab got shifted")
        compose.onNodeWithText("College Gang").assertIsDisplayed()
        assertEquals(Demo.messages, graph.repository.stored.value)
    }

    @Test fun `a Quiet box find says where it is, and a tap opens it and reads nothing`() {
        val graph = Demo.graph()
        graph.repository.stored.value = Demo.messages.map { it.copy(read = false) }
        open(graph)
        val before = graph.repository.stored.value
        type("wifi")
        await("the wifi is down")
        compose.onNodeWithText("WhatsApp, Quiet box").assertIsDisplayed()
        compose.onNodeWithText("the wifi is down", substring = true).performClick()
        compose.waitForIdle()
        assertEquals(listOf("key-12"), graph.opened)
        assertEquals(before, graph.repository.stored.value)
    }

    @Test fun `opening an Inbox find reads that contact as the Inbox does`() {
        val graph = Demo.graph()
        open(graph)
        graph.repository.stored.value = Demo.messages
        type("lab")
        await("Lab got shifted")
        compose.onNodeWithText("Lab got shifted", substring = true).performClick()
        compose.waitForIdle()
        assertEquals(listOf("key-2"), graph.opened)
        val unread = graph.repository.stored.value.filter { !it.read && it.box == Box.INBOX }.map { it.id }
        assertEquals(listOf(1L), unread)
    }

    @Test fun `nothing private is found`() {
        open(Demo.graph())
        for (query in listOf("Priya", "window seat", "funny")) {
            type("wifi")
            await("the wifi is down")
            type(query)
            await("Nothing found")
        }
    }

    @Test fun `nor from somebody who has since become private`() {
        val graph = Demo.graph()
        // Rahul becomes private, and so does a name the Quiet box already holds.
        graph.repository.contacts.value = graph.repository.contacts.value.map { if (it.id == Demo.rahul.id) it.copy(tier = Tier.PRIVATE) else it } +
            Demo.private.copy(id = 9, name = "Vivek", handles = emptyList())
        open(graph)
        for (query in listOf("library", "Rahul", "Vivek")) {
            type("wifi")
            await("the wifi is down")
            type(query)
            await("Nothing found")
        }
        // A group's message stays, as in the Quiet box, without the name.
        type("chai")
        await("Someone: anyone up for chai")
    }

    @Test fun `the Inbox offers no search with nothing to search`() {
        val graph = Demo.graph()
        graph.repository.stored.value = Demo.messages.filter { it.box == Box.VAULT }
        compose.launch(graph)
        compose.tapLabel("Inbox tab")
        compose.onNodeWithContentDescription("Search messages").assertDoesNotExist()
    }

    @Test fun `a find stays one node with its face, and a stranger's has no colour's name`() {
        open(Demo.graph())
        type("wifi")
        await("the wifi is down")
        val row = compose.onNodeWithText("the wifi is down", substring = true).fetchSemanticsNode()
        val said = row.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text } +
            row.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
        assertTrue(said, "Hostel B Wing" in said && "WhatsApp, Quiet box" in said)
        Aura.entries.forEach { assertFalse(said, said.contains(it.label)) }
    }

    private fun shots(suffix: String, fontScale: Float?) {
        val graph = Demo.graph()
        compose.launch(graph, fontScale = fontScale)
        compose.tapLabel("Inbox tab")
        compose.shot("search-1-inbox$suffix")
        compose.tapLabel("Search messages")
        compose.shot("search-2-empty$suffix")
        type("th")
        await("rajma")
        compose.shot("search-3-finds$suffix")
        type("zebra")
        await("Nothing found")
        compose.shot("search-4-none$suffix")
    }

    @Test fun shotsNormal() = shots("", null)

    @Test fun shotsLarge() = shots("-large", 1.5f)

    @Test fun shotLateFind() {
        val graph = Demo.full()
        graph.repository.stored.value += Demo.messages[1].copy(
            id = 300, groupName = "CSE Third Year", senderName = "Karan", contactId = null, box = Box.QUIET,
            text = "first we went round the whole campus looking for a free room and then somebody said the seminar hall was open so we sat there till nine",
        )
        open(graph, 1.5f)
        type("seminar hal")
        await("…")
        compose.shot("search-5-late-large")
        assertTrue(graph.opened.isEmpty())
    }

    private fun faces(suffix: String, fontScale: Float?) {
        val graph = Demo.graph()
        graph.repository.stored.value += Demo.messages[5].copy(id = 301, senderName = "Nikhil", text = "the notes are with me, come and take them")
        open(graph, fontScale)
        type("th")
        await("rajma")
        compose.shot("search-faces$suffix")
    }

    @Test fun shotFaces() = faces("", null)

    @Test fun shotFacesLarge() = faces("-large", 1.5f)

    private fun narrow(name: String, fontScale: Float?) {
        val graph = Demo.graph()
        compose.show(fontScale, width = 320f) {
            NotifGuardApp(graph, FakeVault()) { style, aura, symbol, modifier -> PrivateAnimationPreview(style, aura, symbol, modifier) }
        }
        compose.tapLabel("Inbox tab")
        compose.shot(name)
    }

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun shotNarrow() = narrow("search-6-inbox-narrow", null)

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun shotNarrowLarge() = narrow("search-7-inbox-narrow-large", 1.5f)
}
