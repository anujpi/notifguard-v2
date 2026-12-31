package com.anuj.notifguard

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.ui.discreet
import com.anuj.notifguard.ui.discreetLog
import com.anuj.notifguard.ui.screens.firstGrapheme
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
class UiBehaviourTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun count(text: String) = compose.onAllNodesWithText(text, substring = true, ignoreCase = true).fetchSemanticsNodes().size

    private fun assertNoSecret() {
        assertEquals(0, count("Priya"))
        assertEquals(0, count("window seat"))
        assertEquals(0, compose.onAllNodesWithContentDescription("Priya", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, count("🌙"))
    }

    @Test fun `the orb switches the guard`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.onNodeWithContentDescription("Guard").assertIsOn()
        compose.tapLabel("Guard")
        compose.onNodeWithContentDescription("Guard").assertIsOff()
        assertFalse(graph.repository.settings.value.guardOn)
        compose.onNodeWithText("Everyone can reach you.").assertIsDisplayed()
        compose.tapLabel("Guard")
        assertTrue(graph.repository.settings.value.guardOn)
    }

    @Test fun `a person is added by linking someone who already wrote`() {
        val graph = Demo.graph(privateContact = false)
        compose.launch(graph)
        compose.tapLabel("Add someone", scroll = true)
        compose.tap("Link from recent", scroll = true)
        compose.tap("Sneha Iyer")
        compose.tap("Link 1")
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
        compose.tap("Save")
        compose.onNodeWithText("Link a chat below, so NotifGuard knows it's them.").assertIsDisplayed()
        assertEquals(4, graph.repository.contacts.value.size)
        compose.tap("Add by hand", scroll = true)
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

    @Test fun `the private contact is nowhere outside the vault`() {
        val graph = Demo.graph()
        // Old rows from before they were made private must not surface either.
        graph.repository.stored.value += Demo.messages[0].copy(id = 90, contactId = 4, senderName = Demo.PRIVATE_NAME)
        graph.repository.stored.value += Demo.messages[5].copy(id = 91, senderName = Demo.PRIVATE_NAME, text = "from before")
        graph.repository.settings.value = graph.repository.settings.value.copy(debugLogging = true)
        compose.launch(graph)
        assertNoSecret()
        compose.onNodeWithText("Private").performScrollTo().assertIsDisplayed()
        compose.tapLabel("Inbox tab")
        assertNoSecret()
        compose.tap("Quiet box")
        assertNoSecret()
        assertEquals(0, count("from before"))
        compose.tapLabel("Back")
        compose.tapLabel("Settings tab")
        assertNoSecret()
        compose.tap("Debug log", scroll = true)
        assertNoSecret()
        assertEquals(0, count("secret-entry"))
    }

    @Test fun `the vault stays shut until unlocked and shuts again on leaving`() {
        val vault = FakeVault()
        compose.launch(Demo.graph(), vault)
        compose.tapLabel("Open private messages", scroll = true)
        compose.onNodeWithText("Only you").assertIsDisplayed()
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

    @Test fun `only one private contact can exist`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.tapLabel("Add someone", scroll = true)
        compose.onNodeWithText("Private").assertIsDisplayed()
        compose.onNodeWithText("You already have your one private contact.", substring = true).assertIsDisplayed()
        // The symbol picker offers every emoji, so only the name is meaningful here.
        assertEquals(0, count("Priya"))
    }

    @Test fun `vibration choices play a preview`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.tapLabel("Edit Rahul")
        compose.tap("Bell", scroll = true)
        compose.tap("Heartbeat", scroll = true)
        assertEquals(2, graph.pinged.size)
    }

    @Test fun `settings changes are saved`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.tapLabel("Settings tab")
        compose.tap("Tuck away")
        compose.tap("Apps that may still ping", scroll = true)
        compose.tap("PhonePe")
        assertEquals(setOf("com.phonepe.app"), graph.repository.settings.value.allowedPackages)
        assertEquals("TUCK_AWAY", graph.repository.settings.value.othersMode.name)
    }

    @Test fun `debug entries can be read and cleared`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.tapLabel("Settings tab")
        compose.tap("Debug log", scroll = true)
        compose.onNodeWithText("picked-direct").assertIsDisplayed()
        compose.tap("Rahul Sharma")
        compose.onNodeWithText("\"packageName\": \"com.whatsapp\"", substring = true).assertExists()
        compose.tap("Copy JSON")
        compose.tapLabel("Back")
        compose.tap("Clear")
        compose.onAllNodesWithText("Clear")[1].performClick()
        compose.waitForIdle()
        assertTrue(graph.repository.log.value.isEmpty())
    }

    @Test fun `setup can be skipped and marks itself done`() {
        val graph = Demo.graph()
        graph.repository.settings.value = graph.repository.settings.value.copy(setupDone = false)
        graph.access.current = AccessStatus(false, false, false, false)
        compose.launch(graph)
        compose.tap("Set it up", scroll = true)
        compose.tap("I've added it", scroll = true)
        compose.onNodeWithContentDescription("Never put it to sleep: done").assertExists()
        compose.tap("Skip for now")
        assertTrue(graph.repository.settings.value.setupDone)
        compose.onNodeWithText("Nothing is guarded yet").assertIsDisplayed()
    }

    @Test fun `filters for the private contact`() {
        val contacts = listOf(Demo.rahul, Demo.private)
        val inbox = discreet(Demo.messages.filter { it.box == Box.INBOX } + Demo.messages.filter { it.box == Box.VAULT }, contacts)
        assertTrue(inbox.none { it.senderName == Demo.PRIVATE_NAME || it.contactId == 4L })
        val inGroup = Demo.messages[1].copy(senderName = Demo.PRIVATE_NAME)
        assertEquals("Someone", discreet(listOf(inGroup), contacts).single().senderName)
        assertEquals(3, discreetLog(Demo.log, contacts).size)
    }

    @Test fun `a typed symbol keeps one whole emoji`() {
        assertEquals("🌙", firstGrapheme("🌙⭐"))
        assertEquals(null, firstGrapheme("  "))
    }
}
