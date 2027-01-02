package com.anuj.notifguard

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.StoredMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class InboxNewTest {
    @get:Rule val compose = createComposeRule()

    private val now = System.currentTimeMillis()

    private fun msg(id: Long, contact: Long, text: String, minutes: Int, read: Boolean = false) =
        StoredMessage(id, Box.INBOX, contact, AppNames.WHATSAPP, null, if (contact == 1L) "Rahul" else "Aman", text, now - minutes * 60_000L, read, "key-$id")

    private fun graph(vararg messages: StoredMessage) = Demo.graph().also { it.repository.stored.value = messages.toList() }

    private fun open(graph: FakeGraph, fontScale: Float? = null) {
        compose.launch(graph, fontScale = fontScale)
        compose.tapLabel("Inbox tab")
    }

    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size
    private fun top(text: String) = compose.onNodeWithText(text).getUnclippedBoundsInRoot().top
    private fun heading(text: String) = compose.onNode(hasText(text) and isHeading())

    private val unread = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Unread")

    @Test fun `what is new but not from today says its day`() {
        open(graph(msg(1, 1, "since then", 26 * 60), msg(2, 2, "just now", 0)))
        val time = now - 26 * 60 * 60_000L
        compose.onNodeWithText("${com.anuj.notifguard.ui.dayLabel(com.anuj.notifguard.ui.dayOf(time))}, ${com.anuj.notifguard.ui.clock(time)}", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(com.anuj.notifguard.ui.clock(now), useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun `what is new comes before today, once, and is under its day after`() {
        open(graph(msg(1, 1, "are you there", 20), msg(2, 2, "old one", 60, read = true)))
        heading("New").assertIsDisplayed()
        assertTrue(top("New") < top("are you there"))
        assertTrue(top("are you there") < top("Today"))
        assertTrue(top("Today") < top("old one"))
        assertEquals(1, count("are you there"))
        compose.onNodeWithText("are you there").assert(unread)
        compose.tapLabel("Home tab")
        compose.tapLabel("Inbox tab")
        heading("New").assertDoesNotExist()
        assertTrue(top("Today") < top("are you there"))
    }

    @Test fun `a day left with nothing has no heading`() {
        open(graph(msg(1, 1, "are you there", 5)))
        heading("New").assertIsDisplayed()
        heading("Today").assertDoesNotExist()
    }

    @Test fun `one chat's new messages give one name, the older one higher, and say whose they are`() {
        open(graph(msg(1, 1, "are you there", 20), msg(2, 1, "bro are you coming", 2)))
        // The filter says it, and the block.
        assertEquals(2, count("Rahul"))
        assertTrue(top("are you there") < top("bro are you coming"))
        compose.onNodeWithContentDescription("Rahul, bro are you coming").assert(unread)
        assertEquals(0, compose.onAllNodesWithContentDescription("Rahul, are you there").fetchSemanticsNodes().size)
    }

    @Test fun `blocks go by their newest message, and a filter keeps New`() {
        open(graph(msg(1, 1, "first of Rahul", 30), msg(2, 2, "from Aman", 10), msg(3, 1, "last of Rahul", 2)))
        assertTrue(top("first of Rahul") < top("last of Rahul"))
        assertTrue(top("last of Rahul") < top("from Aman"))
        compose.onAllNodesWithText("Aman").onFirst().performClick()
        compose.waitForIdle()
        heading("New").assertIsDisplayed()
        compose.onNodeWithText("from Aman").assertIsDisplayed()
        assertEquals(0, count("last of Rahul"))
    }

    @Test fun `nine in a block show five, and the rest open in place`() {
        open(graph(*(1..9).map { msg(it.toLong(), 1, "line $it", 40 - it) }.toTypedArray()))
        for (i in 1..4) assertEquals(0, count("line $i"))
        for (i in 5..9) assertEquals(1, count("line $i"))
        compose.onNodeWithText("4 earlier").assertIsDisplayed()
        compose.tapLabel("Show 4 earlier from Rahul")
        for (i in 1..9) assertEquals(1, count("line $i"))
        assertEquals(0, count("4 earlier"))
        assertTrue(top("line 1") < top("line 2"))
    }

    @Test fun `six in a block are all shown`() {
        open(graph(*(1..6).map { msg(it.toLong(), 1, "line $it", 40 - it) }.toTypedArray()))
        for (i in 1..6) assertEquals(1, count("line $i"))
        assertEquals(0, compose.onAllNodesWithText("earlier", substring = true).fetchSemanticsNodes().size)
    }

    @Test fun `somebody private has old rows in none of it`() {
        val graph = graph(
            msg(1, 1, "hello", 3),
            msg(2, Demo.private.id, "window seat", 2),
            msg(3, 2, "from before", 1).copy(contactId = null, senderName = Demo.PRIVATE_NAME),
        )
        open(graph)
        assertEquals(0, count("window seat"))
        assertEquals(0, count("from before"))
        assertEquals(0, compose.onAllNodesWithText(Demo.PRIVATE_NAME, substring = true).fetchSemanticsNodes().size)
    }

    @Test fun inboxNewShot() = shot("inbox-new", null)
    @Test fun inboxNewLarge() = shot("inbox-new-large", 1.5f)

    private fun shot(name: String, fontScale: Float?) {
        open(
            graph(
                msg(1, 1, "are you there", 19), msg(2, 1, "bro are you coming to the library or should I keep the seat", 0),
                StoredMessage(3, Box.INBOX, 3, AppNames.WHATSAPP, "College Gang 🎓", "Sneha", "Lab got shifted to 3 pm", now - 15 * 60_000L, false, "key-3"),
                msg(4, 2, "match at 7, don't be late", 95, read = true), msg(5, 2, "bring the ball", 92, read = true),
                msg(6, 1, "sent you the notes", 60 * 26, read = true),
            ).also { it.answerable.value = setOf(com.anuj.notifguard.data.Chat(1, AppNames.WHATSAPP, null, "key-2")) },
            fontScale,
        )
        compose.shot(name)
    }

    /** Six people, and one who writes nine times. */
    private fun long(): FakeGraph = Demo.full().also { graph ->
        graph.repository.stored.value += (1..9).map { msg(200L + it, 1, if (it == 7) "and bring the charger, mine is dead and the hostel shop is shut today" else "line $it", 200 - it * 20) }
    }

    @Test fun inboxNewLong() {
        open(long())
        compose.shot("inbox-new-long")
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("line 9"))
        compose.shot("inbox-new-long-end")
    }

    @Test @Config(qualifiers = "w832dp-h384dp-land-450dpi") fun inboxNewLand() {
        compose.show(width = 832f) {
            com.anuj.notifguard.ui.NotifGuardApp(long(), FakeVault()) { style, aura, symbol, modifier ->
                com.anuj.notifguard.overlay.PrivateAnimationPreview(style, aura, symbol, modifier)
            }
        }
        compose.tapLabel("Inbox tab")
        compose.shot("inbox-new-land")
    }

    @Test fun inboxAllRead() {
        open(Demo.graph().also { g -> g.repository.stored.value = Demo.messages.map { it.copy(read = true) } })
        heading("New").assertDoesNotExist()
        compose.shot("inbox-all-read")
    }
}
