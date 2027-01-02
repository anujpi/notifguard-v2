package com.anuj.notifguard

import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasImeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.input.ImeAction
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.data.SeenSender
import com.anuj.notifguard.ui.components.sunk
import com.anuj.notifguard.ui.theme.GreenBoard
import com.anuj.notifguard.ui.theme.YellowBoard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a screen reader hears, what the keyboard is asked, and the small dead ends. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class AccessTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun says(state: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state)
    private val named = SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)
    private val clickable = SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)

    private fun add() {
        compose.tapLabel("Add someone", scroll = true)
    }

    private fun name() = compose.onNodeWithContentDescription("Name")

    @Test fun `the name is one line of words, ended by Done`() {
        compose.launch(Demo.graph())
        add()
        name().assert(hasImeAction(ImeAction.Done)).performTextInput("Dev\nRao")
        compose.onNode(hasSetTextAction() and hasText("Dev Rao")).assertIsDisplayed()
    }

    @Test fun `typed text is read, with the field's name beside it`() {
        compose.launch(Demo.graph())
        add()
        name().performTextInput("Dev")
        compose.onNode(hasSetTextAction() and hasText("Dev")).assert(says("Name")).assert(!named)
    }

    @Test fun `name fields ask the keyboard not to learn`() {
        compose.launch(Demo.graph())
        add()
        name().performClick()
        assertUnlearned()
        compose.tap("Type it in", scroll = true)
        compose.onNodeWithContentDescription("Name exactly as the app shows it").performClick()
        assertUnlearned()
    }

    private fun assertUnlearned() {
        compose.waitForIdle()
        val view: View = (compose.onAllNodes(SemanticsMatcher("root") { it.isRoot }).fetchSemanticsNodes().first().root as ViewRootForTest).view
        val info = EditorInfo()
        compose.runOnUiThread { assertTrue(view.onCreateInputConnection(info) != null) }
        assertTrue(info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
    }

    @Test fun `Home says who is switched off, who hasn't written, and when the others did`() {
        val graph = Demo.graph()
        graph.repository.contacts.value = listOf(Demo.rahul, Demo.aman.copy(enabled = false), Contact(9, "Dev"))
        compose.launch(graph)
        compose.onNodeWithContentDescription("Edit Aman").assert(says("Switched off"))
        compose.onNodeWithContentDescription("Edit Dev").assert(says("Not heard from yet"))
        compose.onNodeWithContentDescription("Edit Rahul").assert(SemanticsMatcher("says a time") { node ->
            node.config.getOrNull(SemanticsProperties.StateDescription)?.let { it.endsWith("am") || it.endsWith("pm") } == true
        })
    }

    @Test fun `unread messages say so in the Inbox, and faces read no stray letters`() {
        compose.launch(Demo.graph())
        compose.tapLabel("Inbox tab")
        compose.onNodeWithText("bro are you coming", substring = true).assert(says("Unread"))
        compose.onNodeWithText("sent you the notes").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        assertEquals(0, compose.onAllNodesWithText("R", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun `a sheet is a named pane, not one dead button over a nameless scrim`() {
        compose.launch(Demo.graph())
        add()
        name().performTextInput("Dev")
        compose.tapLabel("Back")
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Discard changes?")).assertIsDisplayed()
        compose.onNodeWithText("hasn't been saved", substring = true).assert(!clickable)
        compose.onNodeWithContentDescription("Dismiss").assert(clickable)
        // A tap on the panel stays there.
        compose.tap("What you changed here hasn't been saved.")
        compose.onNodeWithText("Discard changes?").assertIsDisplayed()
        compose.onNodeWithContentDescription("Dismiss").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Discard changes?").assertDoesNotExist()
    }

    @Test fun `a new person can be linked to a group, which makes it a group`() {
        val graph = Demo.graph()
        compose.launch(graph)
        add()
        compose.tap("Link a recent chat", scroll = true)
        compose.tap("Sneha Iyer")
        compose.onNodeWithText("Hostel B Wing").performScrollTo().assert(hasText("Group", substring = true)).performClick()
        compose.tap("Link 1 chat")
        compose.onNodeWithText("Group").assert(isSelected())
        compose.tapLabel("Save")
        val saved = graph.repository.contacts.value.last()
        assertEquals("Hostel B Wing", saved.name)
        assertEquals("GROUP", saved.kind.name)
    }

    @Test fun `a person with a chat linked is told where the groups are`() {
        compose.launch(Demo.graph())
        compose.tapLabel("Edit Aman")
        compose.tap("Link a recent chat", scroll = true)
        compose.onNodeWithText("Hostel B Wing").assertDoesNotExist()
        compose.onNodeWithContentDescription("Search names").performTextInput("Hostel")
        compose.onNodeWithText("Looking for a group? Choose Group first.").assertIsDisplayed()
    }

    @Test fun `a private contact is still offered people only`() {
        compose.launch(Demo.graph(privateContact = false))
        add()
        compose.tap("Private")
        compose.tap("Link a recent chat", scroll = true)
        compose.onNodeWithText("Hostel B Wing").assertDoesNotExist()
    }

    @Test fun `what is missing names both ways to get there, and an empty list offers typing`() {
        val graph = Demo.graph()
        graph.repository.seen.value = emptyList<SeenSender>()
        compose.launch(graph)
        add()
        compose.onNodeWithText("To save, link a recent chat, or add a name and a chat").assertIsDisplayed()
        compose.tap("Link a recent chat", scroll = true)
        compose.onNode(hasText("Type it in") and SemanticsMatcher("in the sheet") { node ->
            generateSequence(node) { it.parent }.any { SemanticsProperties.PaneTitle in it.config }
        }).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Name exactly as the app shows it").assertIsDisplayed()
    }

    @Test fun `other apps past the first four are counted`() {
        compose.launch(Demo.graph())
        add()
        compose.tap("Type it in", scroll = true)
        compose.onNodeWithText("Other").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("3 more. Search by name to find yours.").performScrollTo().assertIsDisplayed()
    }

    @Test fun `a failed unlock is announced`() {
        compose.launch(Demo.graph(), FakeVault())
        compose.tapLabel("Open private messages", scroll = true)
        compose.onNodeWithText("Your fingerprint or PIN opens this.")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test fun `a pressed flat plate keeps its words readable`() {
        fun contrast(a: Color, b: Color) = (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)
        listOf(GreenBoard, YellowBoard).forEach { assertTrue(contrast(sunk(it), it.ink) >= 4.5f) }
    }

    @Test fun `with a chat linked, only the name is asked for`() {
        compose.launch(Demo.graph())
        add()
        compose.tap("Type it in", scroll = true)
        compose.tap("Number")
        compose.field("Phone number").performTextInput("9876543210")
        compose.tap("Add")
        compose.onNodeWithText("To save, add a name").assertIsDisplayed()
    }
}
