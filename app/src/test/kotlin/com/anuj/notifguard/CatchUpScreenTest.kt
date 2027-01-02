package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsActions
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.ModeRun
import com.anuj.notifguard.data.Backup
import com.anuj.notifguard.data.bringBack
import kotlinx.coroutines.runBlocking
import com.anuj.notifguard.core.ModeId
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.startFor
import com.anuj.notifguard.data.Box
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class CatchUpScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val now = System.currentTimeMillis()
    private fun ago(minutes: Int) = now - minutes * 60_000L

    private var ids = 100L
    private fun msg(text: String, minutes: Int, sender: String, box: Box = Box.QUIET, contact: Long? = null, group: String? = null, read: Boolean = false) =
        StoredMessage(++ids, box, contact, AppNames.WHATSAPP, group, sender, text, ago(minutes), read, "k$ids")

    /** A lecture that ran from 70 to 10 minutes ago. */
    private fun graph(messages: List<StoredMessage> = waited()): FakeGraph = Demo.graph().also { graph ->
        graph.repository.settings.value = graph.repository.settings.value.copy(othersMode = OthersMode.TUCK_AWAY).startFor(ModeId.LECTURE, 60, ago(70))
        graph.repository.stored.value = messages
    }

    private fun waited() = listOf(
        msg("anyone up for chai", 40, "Vivek", group = "Hostel B Wing"),
        msg("the wifi is down again", 39, "Nikhil", group = "Hostel B Wing"),
        msg("where are you? the lab has started", 35, "Sneha Iyer"),
        msg("ok see you", 30, "Sneha Iyer"),
        msg("bro sent you the notes", 25, "Rahul", Box.INBOX, 1),
        // Before the mode, after it, and read already: none of these waited.
        msg("too early", 90, "Early Bird"),
        msg("too late", 2, "Late Comer"),
        msg("seen that one", 20, "Aman", Box.INBOX, 2, read = true),
    )

    /** Rahul's line in the sheet; Home behind it shows the same words. */
    private fun theirLine() = compose.onNode(hasText("Rahul") and hasText("bro sent you the notes"))

    private val line = "Lecture is over. 5 messages waited"

    private fun none(text: String) = assertTrue(text, compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty())

    @Test fun `Home says what waited once the mode is over`() {
        compose.launch(graph())
        compose.onNodeWithText(line).assertIsDisplayed()
        compose.shot("catchup-home")
    }

    @Test fun `dismissed, it is gone for good`() {
        val graph = graph()
        compose.launch(graph)
        compose.tap("Dismiss")
        none("is over")
        assertTrue(graph.repository.settings.value.caughtUp != null)
        compose.tapLabel("Inbox tab")
        compose.tapLabel("Home tab")
        none("is over")
    }

    @Test fun `opened, the line goes and the sheet has one line a chat with what tells`() {
        val graph = graph()
        compose.launch(graph)
        compose.tap("Catch up")
        none("is over")
        compose.onNodeWithText("5 messages from 3 chats").assertIsDisplayed()
        compose.onNodeWithText("where are you? the lab has started").assertIsDisplayed()
        compose.onNodeWithText("Vivek: anyone up for chai").assertIsDisplayed()
        theirLine().assertIsDisplayed()
        none("too early")
        none("too late")
        compose.shot("catchup-sheet")
        compose.tap("where are you? the lab has started")
        assertEquals(1, graph.opened.size)
        none("5 messages from 3 chats")
    }

    @Test fun `a picked person's line opens their chat and reads it, as the Inbox does`() {
        val graph = graph()
        compose.launch(graph)
        compose.tap("Catch up")
        theirLine().performClick()
        compose.waitForIdle()
        assertTrue(graph.repository.stored.value.single { it.text == "bro sent you the notes" }.read)
    }

    @Test fun `the sheet leads to the Quiet box`() {
        compose.launch(graph())
        compose.tap("Catch up")
        compose.tap("Open Quiet box")
        compose.onNodeWithText("Clear all").assertExists()
    }

    @Test fun `no line while a mode is on, with the guard off, or when nothing waited`() {
        val graph = graph()
        graph.repository.settings.value = graph.repository.settings.value.startFor(ModeId.SLEEP, 60, now)
        compose.launch(graph)
        none("is over")
        graph.repository.settings.value = graph(emptyList()).repository.settings.value.guard(false)
        compose.waitForIdle()
        none("is over")
        graph.repository.settings.value = graph.repository.settings.value.guard(true)
        compose.waitForIdle()
        compose.onNodeWithText(line).assertIsDisplayed()
        graph.repository.stored.value = emptyList()
        compose.waitForIdle()
        none("is over")
    }

    @Test fun `more than twelve hours on there is no line`() {
        val graph = graph()
        graph.repository.settings.value = graph.repository.settings.value.startFor(ModeId.LECTURE, 60, ago(14 * 60))
        graph.repository.stored.value = listOf(msg("hello", 13 * 60 + 30, "Sneha"))
        compose.launch(graph)
        none("is over")
    }

    @Test fun `somebody who gets through the mode did not wait`() {
        val graph = graph()
        graph.repository.contacts.value = graph.repository.contacts.value.map { if (it.id == 1L) it.copy(modes = setOf(ModeId.LECTURE)) else it }
        compose.launch(graph)
        compose.onNodeWithText("Lecture is over. 4 messages waited").assertIsDisplayed()
    }

    @Test fun `a private person is nowhere, by name, words or count`() {
        val graph = graph(
            waited() + listOf(
                msg("I saved you a seat", 33, Demo.PRIVATE_NAME),
                msg("are you free?", 32, Demo.PRIVATE_NAME, Box.VAULT, 4),
                msg("call me", 31, Demo.PRIVATE_NAME, Box.INBOX, 4),
                msg("urgent, where is ${Demo.PRIVATE_NAME}?", 29, "Vivek", group = "Hostel B Wing"),
                msg("hi", 28, "Someone", group = "Plans with ${Demo.PRIVATE_NAME}"),
            ),
        )
        compose.launch(graph)
        // Only Vivek's counts, with the five: the words that name her are never quoted.
        compose.onNodeWithText("Lecture is over. 6 messages waited").assertIsDisplayed()
        compose.tap("Catch up")
        compose.onNodeWithText("6 messages from 3 chats").assertIsDisplayed()
        for (words in listOf(Demo.PRIVATE_NAME, "saved you", "are you free", "call me", "Plans with")) none(words)
    }

    @Test fun `what somebody private said in a group is never the line picked out`() {
        compose.launch(graph(listOf(msg("urgent, call me now", 33, "Someone", group = "Hostel B Wing"), msg("ok", 32, "Vivek", group = "Hostel B Wing"))))
        compose.tap("Catch up")
        compose.onNodeWithText("Vivek: ok").assertIsDisplayed()
        none("call me now")
    }

    @Test fun `somebody picked who has turned private does not show`() {
        val graph = graph()
        compose.launch(graph)
        compose.onNodeWithText(line).assertIsDisplayed()
        graph.repository.contacts.value = graph.repository.contacts.value.map { if (it.id == 1L) it.copy(tier = Tier.PRIVATE) else it }
        compose.waitForIdle()
        compose.onNodeWithText("Lecture is over. 4 messages waited").assertIsDisplayed()
        compose.tap("Catch up")
        none("sent you the notes")
        compose.onNodeWithText("4 messages from 2 chats").assertIsDisplayed()
    }

    @Test fun `what has been caught up on stays with the phone, not in a backup`() = runBlocking {
        val repository = FakeRepository()
        val mine = ModeRun(ModeId.EXAM, 1, 2)
        repository.settings.value = GuardSettings(endedRun = mine, caughtUp = 2)
        repository.bringBack(Backup(emptyList(), GuardSettings(endedRun = ModeRun(ModeId.SLEEP, 3, 4), caughtUp = 4)))
        assertEquals(mine, repository.settings.value.endedRun)
        assertEquals(2L, repository.settings.value.caughtUp)
    }

    /** Twelve messages from nine chats, long names and long words. */
    private fun many() = List(9) {
        msg(
            if (it == 0) "can you send me the assignment before the portal closes tonight, I lost my copy" else "the hall ticket is on the portal",
            60 - it * 3, if (it == 1) "Venkatanarasimharajuvaripeta Subramaniam" else "Chat number $it",
        )
    } + listOf(msg("ok", 20, "Chat number 2"), msg("fine", 19, "Chat number 2"), msg("sure", 18, "Chat number 3"))

    @Test fun `the Quiet box sums up what is new, and opens the same sheet`() {
        compose.launch(graph(many()))
        compose.tapLabel("Inbox tab")
        compose.tap("Quiet box")
        compose.tap("Catch up on 9 chats")
        compose.onNodeWithText("and 3 more chats").performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithText("Open Quiet box").fetchSemanticsNodes().let { assertEquals(0, it.size) }
        compose.shot("catchup-quiet-sheet")
        compose.tapLabel("Close")
        compose.shot("catchup-quiet-head")
    }

    @Test fun `too little that is new and the Quiet box offers nothing`() {
        compose.launch(graph(listOf(msg("a", 5, "One"), msg("b", 4, "Two"), msg("c", 3, "Two"), msg("d", 2, "Two"))))
        compose.tapLabel("Inbox tab")
        compose.tap("Quiet box")
        none(" chats")
    }

    /** Nothing runs off the side of the phone, no line breaks inside a word, and nothing is left unsaid. */
    private fun assertNothingClipped() {
        val texts = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()
        assertFalse(texts.isEmpty())
        val width = compose.onRoot().fetchSemanticsNode().size.width
        texts.forEach { node ->
            val results = mutableListOf<TextLayoutResult>()
            node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
            val layout = results.firstOrNull() ?: return@forEach
            val text = layout.layoutInput.text.text
            // A long name may drop its last words, as names do.
            if (text.startsWith("Venkata")) return@forEach
            assertTrue(text, node.positionInRoot.x >= 0 && node.positionInRoot.x + node.size.width <= width)
            assertFalse(text, (0 until layout.lineCount).any(layout::isLineEllipsized))
            for (i in 0 until layout.lineCount - 1) {
                val end = layout.getLineEnd(i)
                assertTrue(text, end == 0 || end >= text.length || !text[end - 1].isLetter() || !text[end].isLetter())
            }
        }
    }

    @Config(qualifiers = "w360dp-h640dp-xxhdpi")
    @Test fun `large text on a small phone`() {
        compose.launch(graph(many()), fontScale = 1.5f)
        compose.onNodeWithText("Lecture is over. 12 messages waited").performScrollTo().assertIsDisplayed()
        assertNothingClippedAfter("catchup-small-home")
        compose.tap("Catch up", scroll = true)
        assertNothingClippedAfter("catchup-small-sheet")
        compose.onNodeWithText("Open Quiet box").assertIsDisplayed()
        compose.onNodeWithText("and 3 more chats").performScrollTo().assertIsDisplayed()
        compose.shot("catchup-small-sheet-end")
    }

    private fun assertNothingClippedAfter(name: String) {
        compose.shot(name)
        assertNothingClipped()
    }
}
