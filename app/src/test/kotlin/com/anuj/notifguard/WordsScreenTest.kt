package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class WordsScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val four = listOf("exam", "deadline", "परीक्षा", "hall ticket")

    private fun open(graph: FakeGraph = Demo.graph(), fontScale: Float? = null): FakeGraph {
        compose.launch(graph, fontScale = fontScale)
        compose.tap("Settings")
        compose.tap("What else gets through", scroll = true)
        compose.tap("Words that get through", scroll = true)
        return graph
    }

    private fun type(word: String) {
        compose.field("Add a word").performTextInput(word)
        compose.waitForIdle()
    }

    private val FakeGraph.words get() = repository.settings.value.words

    @Test fun `words are added by the plate and by the keyboard, and removed`() {
        val graph = open()
        compose.onNodeWithText("No words yet").assertIsDisplayed()
        type("  exam ")
        compose.tap("Add")
        type("deadline")
        compose.field("Add a word").performImeAction()
        compose.waitForIdle()
        assertEquals(listOf("exam", "deadline"), graph.words)
        assertEquals(0, compose.onAllNodesWithText("No words yet").fetchSemanticsNodes().size)
        compose.tapLabel("Remove exam")
        assertEquals(listOf("deadline"), graph.words)
    }

    @Test fun `the same word twice and a single letter are not added`() {
        val graph = open()
        type("Exam")
        compose.tap("Add")
        type("EXAM")
        compose.tap("Add")
        type("a")
        compose.tap("Add")
        assertEquals(listOf("Exam"), graph.words)
    }

    @Test fun `twenty is the most`() {
        val graph = Demo.graph()
        graph.repository.settings.value = graph.repository.settings.value.copy(words = (1..19).map { "word $it" })
        open(graph)
        type("last one")
        compose.tap("Add")
        assertEquals(20, graph.words.size)
        compose.onNodeWithText("That's 20, the most there can be.").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText("Add").fetchSemanticsNodes().size)
        compose.shot("words-full")
    }

    private fun shots(suffix: String, fontScale: Float?) {
        val graph = open(fontScale = fontScale)
        compose.shot("words-empty$suffix")
        graph.repository.settings.value = graph.repository.settings.value.copy(words = four)
        compose.waitForIdle()
        compose.shot("words-four$suffix")
        compose.tapLabel("Back")
        compose.onNodeWithText("Words that get through").performScrollTo()
        compose.waitForIdle()
        compose.shot("words-settings$suffix")
    }

    @Test fun `shots at normal text`() = shots("", null)
    @Test fun `shots at large text`() = shots("-large", 1.5f)
}
