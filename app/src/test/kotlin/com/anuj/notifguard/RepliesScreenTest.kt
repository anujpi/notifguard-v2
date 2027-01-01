package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextRange
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.data.Chat
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** His own short answers: offered over a reply field, and edited on their page. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class RepliesScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val rahul = Chat(1, AppNames.WHATSAPP, null, "key-1")
    private val priya = Chat(4, AppNames.WHATSAPP, null, "key-22")
    private val first = "On my way"
    private val usual = listOf(first, "In class, will call later", "Ok")

    private fun graph(answers: List<String>? = null) = Demo.graph().also { g ->
        g.answerable.value = setOf(rahul, priya)
        if (answers != null) g.repository.settings.value = g.repository.settings.value.copy(answers = answers)
    }

    private val FakeGraph.answers get() = repository.settings.value.answers
    private val chips get() = compose.onAllNodesWithContentDescription("Use ", substring = true).fetchSemanticsNodes().size
    private val cursor get() = compose.field("Your reply").fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]

    @Test fun `a chip fills the field and only Send sends, to that chat`() {
        val graph = graph()
        compose.launch(graph)
        compose.tapLabel("Reply to Rahul")
        assertEquals(3, chips)
        compose.tapLabel("Use $first")
        assertEquals(emptyList<Pair<Chat, String>>(), graph.replied)
        compose.onNodeWithText(first).assertIsDisplayed()
        assertEquals(TextRange(first.length), cursor)
        assertEquals(0, chips)
        compose.onNodeWithText("Send").assertIsEnabled()
        compose.tap("Send")
        assertEquals(listOf(rahul to first), graph.replied)
    }

    @Test fun `the chips go with words in the field and come back with it empty`() {
        compose.launch(graph())
        compose.tapLabel("Reply to Rahul")
        compose.field("Your reply").performTextInput("a")
        compose.waitForIdle()
        assertEquals(0, chips)
        compose.field("Your reply").performTextClearance()
        compose.waitForIdle()
        assertEquals(3, chips)
    }

    @Test fun `an empty list offers nothing`() {
        compose.launch(graph(emptyList()))
        compose.tapLabel("Reply to Rahul")
        compose.onNodeWithText("Send").assertIsDisplayed()
        assertEquals(0, chips)
    }

    @Test fun `the vault has them, and none where the chat can't be answered`() {
        val graph = graph()
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        compose.tapLabel("Use Ok")
        assertEquals(emptyList<Pair<Chat, String>>(), graph.replied)
        compose.tap("Send")
        assertEquals(listOf(priya to "Ok"), graph.replied)
        assertEquals(3, chips)
        // The field stays with that chat, which can't be answered any more.
        compose.runOnUiThread { graph.answerable.value = emptySet() }
        compose.waitForIdle()
        assertEquals(0, chips)
    }

    @Test fun `words filled for a group don't turn to the chat with just them`() {
        val group = Chat(4, AppNames.WHATSAPP, "Cousins", "key-99")
        val graph = graph()
        graph.answerable.value = setOf(group)
        graph.repository.stored.value += Demo.messages.first { it.contactId == 4L }.copy(id = 99, notificationKey = "key-99", groupName = "Cousins", time = System.currentTimeMillis())
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        compose.tapLabel("Use Ok")
        compose.runOnUiThread { graph.answerable.value = setOf(group, priya) }
        compose.waitForIdle()
        compose.onNodeWithText("To Cousins, a group in WhatsApp").assertIsDisplayed()
        compose.tap("Send")
        assertEquals(listOf(group to "Ok"), graph.replied)
    }

    private fun open(graph: FakeGraph = Demo.graph(), fontScale: Float? = null): FakeGraph {
        compose.launch(graph, fontScale = fontScale)
        compose.tap("Settings")
        compose.tap("Quick replies", scroll = true)
        return graph
    }

    private fun type(reply: String) {
        compose.field("Add a reply").performTextInput(reply)
        compose.waitForIdle()
    }

    @Test fun `replies are added and removed, and an emptied list stays empty`() {
        val graph = open()
        usual.forEach { compose.tapLabel("Remove $it") }
        assertEquals(emptyList<String>(), graph.answers)
        compose.onNodeWithText("No quick replies").assertIsDisplayed()
        type("👍")
        compose.tap("Add")
        type("  k ")
        compose.field("Add a reply").performImeAction()
        compose.waitForIdle()
        type("K")
        compose.tap("Add")
        assertEquals(listOf("👍", "k"), graph.answers)
    }

    @Test fun `eight is the most, and eighty characters, with no emoji cut in half`() {
        val graph = open(graph((1..7).map { "reply $it" }))
        type("a".repeat(79) + "👍")
        compose.tap("Add")
        assertEquals("a".repeat(79), graph.answers.last())
        assertEquals(8, graph.answers.size)
        compose.onNodeWithText("That's 8, the most there can be.").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText("Add").fetchSemanticsNodes().size)
    }

    private fun pageShots(suffix: String, fontScale: Float?) {
        val graph = open(fontScale = fontScale)
        compose.shot("replies$suffix")
        graph.repository.settings.value = graph.repository.settings.value.copy(answers = emptyList())
        compose.waitForIdle()
        compose.shot("replies-empty$suffix")
        graph.repository.settings.value = graph.repository.settings.value.copy(
            answers = usual + listOf("👍", "Can't talk now, I will call you back as soon as the lab is over, promise"),
        )
        compose.waitForIdle()
        compose.shot("replies-long$suffix")
        compose.tapLabel("Back")
        compose.onNodeWithText("Quick replies").performScrollTo()
        compose.waitForIdle()
        compose.shot("replies-settings$suffix")
    }

    private fun answerShots(suffix: String, fontScale: Float?) {
        compose.launch(graph(), FakeVault(succeeds = true), fontScale)
        compose.tapLabel("Reply to Rahul")
        compose.shot("replies-sheet$suffix")
        compose.tapLabel("Use $first")
        compose.shot("replies-sheet-filled$suffix")
        compose.tapLabel("Close")
        compose.tapLabel("Open private messages", scroll = true)
        compose.shot("replies-vault$suffix")
        compose.tapLabel("Use $first")
        compose.shot("replies-vault-filled$suffix")
    }

    @Test fun `a long reply is one chip that ends in dots`() {
        compose.launch(graph(listOf("Can't talk now, I will call you back as soon as the lab is over, promise", "Ok")), fontScale = 1.5f)
        compose.tapLabel("Reply to Rahul")
        compose.shot("replies-sheet-long")
    }

    @Test fun `page shots at normal text`() = pageShots("", null)
    @Test fun `page shots at large text`() = pageShots("-large", 1.5f)
    @Test fun `answer shots at normal text`() = answerShots("", null)
    @Test fun `answer shots at large text`() = answerShots("-large", 1.5f)
}
