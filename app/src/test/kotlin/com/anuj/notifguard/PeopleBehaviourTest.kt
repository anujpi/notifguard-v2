package com.anuj.notifguard

import com.anuj.notifguard.core.BannerStyle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onLast
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.ui.screens.firstGrapheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The editor, linking chats, and the vault. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class PeopleBehaviourTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun count(text: String) = compose.onAllNodesWithText(text, substring = true, ignoreCase = true).fetchSemanticsNodes().size

    private fun says(state: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state)

    private fun assertNoSecret() {
        assertEquals(0, count("Priya"))
        assertEquals(0, count("window seat"))
        assertEquals(0, compose.onAllNodesWithContentDescription("Priya", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, count("🌙"))
    }

    @Test fun `a person is added by linking someone who already wrote`() {
        val graph = Demo.graph(privateContact = false)
        compose.launch(graph)
        compose.tapLabel("Add someone", scroll = true)
        compose.tap("Link a recent chat", scroll = true)
        compose.tap("Sneha Iyer")
        compose.tap("Link 1 chat")
        compose.tap("Save")
        val saved = graph.repository.contacts.value.single { it.name == "Sneha Iyer" }
        assertEquals(graph.repository.seen.value[1].handles, saved.handles)
        assertEquals(Tier.PICKED, saved.tier)
        compose.onNodeWithContentDescription("Guard").assertIsDisplayed()
    }

    @Test fun `saving needs a name and a way to recognise them`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.tapLabel("Add someone", scroll = true)
        compose.onNodeWithContentDescription("Name").performTextInput("Dev")
        // Save stays found as "Save", can't be pressed, and says what is missing, as does the chats section.
        compose.onNodeWithContentDescription("Save").assertIsNotEnabled().assert(says("Link a chat")).performClick()
        compose.onNodeWithText("Link a chat, so the guard knows it's them").assertIsDisplayed()
        assertEquals(4, graph.repository.contacts.value.size)
        compose.tap("Type it in", scroll = true)
        compose.onNodeWithContentDescription("Name exactly as the app shows it").performTextInput("Dev K")
        compose.tap("Add")
        compose.tap("Save")
        val dev = graph.repository.contacts.value.single { it.name == "Dev" }
        assertEquals(HandleType.NAME to "Dev K", dev.handles.single().let { it.type to it.value })
    }

    @Test fun `leaving with unsaved changes asks first`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.tapLabel("Edit Rahul")
        compose.onNodeWithContentDescription("Name").performTextInput("x")
        compose.tapLabel("Back")
        compose.onNodeWithText("Discard changes?").assertIsDisplayed()
        compose.tap("Discard")
        compose.onNodeWithContentDescription("Guard").assertIsDisplayed()
        assertEquals("Rahul", graph.repository.contacts.value.first { it.id == 1L }.name)
    }

    @Test fun `the vault stays shut until unlocked and shuts again on leaving`() {
        val vault = FakeVault()
        compose.launch(Demo.graph(), vault)
        compose.tapLabel("Open private messages", scroll = true)
        compose.onNodeWithText("Private").assertIsDisplayed()
        compose.onNodeWithText("Unlock").assertIsDisplayed()
        assertNoSecret()
        vault.succeeds = true
        compose.tap("Unlock")
        compose.onNodeWithText(Demo.PRIVATE_NAME).assertIsDisplayed()
        compose.onNodeWithText("I saved you the window seat").assertIsDisplayed()
        compose.tapLabel("Back")
        assertFalse(vault.unlocked.value)
        assertNoSecret()
    }

    @Test fun `the prompt appears once on the way in and never on the way out`() {
        val vault = FakeVault(succeeds = true)
        compose.launch(Demo.graph(), vault)
        compose.tapLabel("Open private messages", scroll = true)
        compose.tap("Edit")
        compose.onNodeWithContentDescription("Name").assertExists()
        compose.tapLabel("Back")
        compose.tapLabel("Back")
        assertEquals(1, vault.prompts)
        assertFalse(vault.unlocked.value)
    }

    @Test fun `locking takes private words off screen at once, with no fade`() {
        val vault = FakeVault(succeeds = true)
        compose.launch(Demo.graph(), vault)
        compose.tapLabel("Open private messages", scroll = true)
        compose.onNodeWithText("I saved you the window seat").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { vault.lock() }
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        assertNoSecret()
    }

    @Test fun `the editor is kept out of screenshots before anything was unlocked`() {
        fun secure() = compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
        compose.launch(Demo.graph(privateContact = false))
        assertFalse(secure())
        compose.tapLabel("Add someone", scroll = true)
        compose.tap("Private")
        assertTrue(secure())
        compose.tapLabel("Back")
        compose.tap("Discard")
        assertFalse(secure())
    }

    @Test fun `a second private person can be added`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.tapLabel("Add someone", scroll = true)
        compose.tap("Private")
        // The symbol picker offers every emoji, so only the name is meaningful here.
        assertEquals(0, count("Priya"))
        compose.onNodeWithContentDescription("Name").performTextInput("Zoya")
        compose.tap("Type it in", scroll = true)
        compose.onNodeWithContentDescription("Name exactly as the app shows it").performTextInput("Zoya K")
        compose.tap("Add")
        compose.tap("Save")
        assertEquals(setOf(Demo.PRIVATE_NAME, "Zoya"), graph.repository.contacts.value.filter { it.tier == Tier.PRIVATE }.map { it.name }.toSet())
        // Home says there is something private, never who or how many.
        compose.onAllNodesWithContentDescription("Open private messages").assertCountEquals(1)
        assertEquals(0, count("Zoya"))
    }

    private val zoya = Demo.private.copy(id = 9, name = "Zoya", symbol = "⭐", handles = Demo.aman.handles)

    private fun two() = Demo.graph().apply {
        repository.contacts.value += zoya
        repository.stored.value += Demo.messages.first { it.box == Box.VAULT }
            .copy(id = 30, contactId = 9, senderName = "Zoya", text = "only for zoya", time = System.currentTimeMillis(), read = false)
        repository.stored.value = repository.stored.value.map { if (it.contactId == 4L) it.copy(read = false) else it }
    }

    @Test fun `several private people are listed behind the lock, each with their own messages`() {
        val graph = two()
        val vault = FakeVault()
        compose.launch(graph, vault)
        compose.tapLabel("Open private messages", scroll = true)
        assertNoSecret()
        assertEquals(0, count("Zoya"))
        vault.succeeds = true
        compose.tap("Unlock")
        compose.onNodeWithText(Demo.PRIVATE_NAME).assertIsDisplayed()
        compose.onNodeWithText("Zoya").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("only for zoya").assertIsDisplayed()
        assertEquals(0, count("window seat"))
        // Only hers were read.
        assertEquals(setOf(4L), graph.repository.stored.value.filter { it.box == Box.VAULT && !it.read }.map { it.contactId }.toSet())
        compose.tapLabel("Back")
        compose.onNodeWithText(Demo.PRIVATE_NAME).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("I saved you the window seat").assertIsDisplayed()
        assertEquals(0, count("only for zoya"))
        assertTrue(vault.unlocked.value)
    }

    @Test fun `deleting one private person keeps the other's messages`() {
        val graph = two()
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        compose.onNodeWithText("Zoya").performClick()
        compose.tap("Edit")
        compose.tap("Delete", scroll = true)
        compose.onAllNodesWithText("Delete").onLast().performClick()
        compose.waitForIdle()
        val kept = graph.repository.stored.value.filter { it.box == Box.VAULT }
        assertEquals(setOf(4L), kept.map { it.contactId }.toSet())
        assertEquals(3, kept.size)
        assertEquals(listOf(4L), graph.repository.contacts.value.filter { it.tier == Tier.PRIVATE }.map { it.id })
    }

    @Test fun `vibration choices play a preview`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.tapLabel("Edit Rahul")
        compose.tap("When they write", scroll = true)
        compose.tap("Bell", scroll = true)
        compose.tap("Two beats", scroll = true)
        assertEquals(2, graph.pinged.size)
    }

    @Test fun `the button says why it can't save`() {
        compose.launch(Demo.graph())
        compose.tapLabel("Add someone", scroll = true)
        compose.onNodeWithContentDescription("Save").assertIsNotEnabled().assert(says("Add a name"))
        compose.tapLabel("Back")
        compose.tapLabel("Edit Rahul")
        compose.onNodeWithContentDescription("Save").assertDoesNotExist()
        compose.onNodeWithContentDescription("Name").performTextInput("x")
        compose.onNodeWithContentDescription("Save").assertIsEnabled()
    }

    @Test fun `closed lines say what is set and open one at a time`() {
        compose.launch(Demo.graph())
        compose.tapLabel("Edit Aman")
        fun line(title: String) = compose.onNodeWithText(title)
        line("When they write").assert(says("Collapsed") and hasText("Phone's own, Double"))
        line("Cord and symbol").assert(says("Collapsed") and hasContentDescription("Blue, ⚽"))
        compose.onNodeWithText("Two beats").assertDoesNotExist()

        compose.tap("When they write", scroll = true)
        line("When they write").assert(says("Expanded"))
        listOf("Soft", "Bell", "Silent", "Tick", "Two beats", "Long", "None").forEach { compose.onNodeWithText(it).assertExists() }

        compose.tap("Cord and symbol", scroll = true)
        line("Cord and symbol").assert(says("Expanded")).assertIsDisplayed()
        line("When they write").assert(says("Collapsed"))
        compose.onNodeWithText("Two beats").assertDoesNotExist()
        listOf("Red", "Lime", "First letter of their name", "Or type your own emoji").forEach { compose.onNodeWithContentDescription(it).assertExists() }

        compose.tap("Cord and symbol", scroll = true)
        line("Cord and symbol").assert(says("Collapsed"))
        compose.onNodeWithContentDescription("Or type your own emoji").assertDoesNotExist()
        compose.onNodeWithText("Ping me when they write in groups too").assertExists()
        compose.onNodeWithText("Can reach you").assertExists()
        compose.onNodeWithText("Delete").assertExists()
    }

    @Test fun `a private contact's animation is one line away`() {
        val graph = Demo.graph()
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        compose.tap("Edit")
        compose.onNodeWithText("On your screen").assert(says("Collapsed") and hasText("Plug in"))
        compose.onNodeWithText("Play it at the top").assertDoesNotExist()
        compose.tap("On your screen", scroll = true)
        listOf("Pluck", "Draw", "Marble", "Cat", "Sloth", "Play it at the top").forEach { compose.onNodeWithText(it).assertExists() }
        compose.tap("Sloth", scroll = true)
        compose.tap("Play it at the top", scroll = true)
        val shown = graph.shown.last() as Banner.Private
        assertEquals(PrivateStyle.SLOTH, shown.contact.privateStyle)
        assertTrue(shown.sample)
        compose.tap("When they write", scroll = true)
        compose.onNodeWithText("Never a sound, only vibration.").assertExists()
        compose.onNodeWithText("Play it at the top").assertDoesNotExist()
        compose.onNodeWithText("Keep them hidden").assertExists()
    }

    @Test fun `a person's animation can be chosen, tried and is kept`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.tapLabel("Edit Aman")
        compose.onNodeWithText("On your screen").assert(says("Collapsed") and hasText("Marble"))
        compose.tap("On your screen", scroll = true)
        compose.onNodeWithContentDescription("Preview").assertExists()
        compose.tap("Cat", scroll = true)
        compose.tap("Play it at the top", scroll = true)
        val shown = graph.shown.last()
        assertEquals(BannerStyle.CAT, shown.contact.bannerStyle)
        assertTrue(shown.sample)
        compose.tapLabel("Save")
        assertEquals(BannerStyle.CAT, graph.repository.contacts.value.first { it.name == "Aman" }.bannerStyle)
    }

    @Test fun `a typed symbol keeps one whole emoji`() {
        assertEquals("🌙", firstGrapheme("🌙⭐"))
        assertEquals(null, firstGrapheme("  "))
    }
}
