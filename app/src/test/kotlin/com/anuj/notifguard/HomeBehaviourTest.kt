package com.anuj.notifguard

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.ui.discreet
import com.anuj.notifguard.ui.discreetLog
import com.anuj.notifguard.ui.screens.openStepLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import com.anuj.notifguard.core.AppWay
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.ui.NotifGuardApp
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Home, setup, Settings, the debug log, and what may never show outside the vault. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class HomeBehaviourTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** The apps that go with everyone else are one row until it is opened. */
    private fun openRest() {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Every other app"))
        compose.tap("Every other app")
    }

    private fun count(text: String) = compose.onAllNodesWithText(text, substring = true, ignoreCase = true).fetchSemanticsNodes().size

    private fun assertNoSecret() {
        assertEquals(0, count("Priya"))
        assertEquals(0, count("window seat"))
        assertEquals(0, compose.onAllNodesWithContentDescription("Priya", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, count("🌙"))
    }

    @Test fun `the lever switches the guard`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.onNodeWithContentDescription("Guard").assertIsOn()
        compose.tapLabel("Guard")
        compose.onNodeWithContentDescription("Guard").assertIsOff()
        assertFalse(graph.repository.settings.value.guardOn)
        compose.onNodeWithText("Everyone can reach you").assertIsDisplayed()
        compose.tapLabel("Guard")
        assertTrue(graph.repository.settings.value.guardOn)
    }

    @Test fun `the lever stays put whatever Home says`() {
        val graph = Demo.graph()
        compose.launch(graph)
        fun place() = compose.onNodeWithContentDescription("Guard").fetchSemanticsNode().positionInRoot
        val all = place()
        compose.tapLabel("Guard")
        assertEquals("guard off", all, place())
        graph.repository.contacts.value = listOf(Demo.rahul)
        compose.waitForIdle()
        assertEquals("one chat, guard off", all, place())
        compose.tapLabel("Guard")
        assertEquals("one chat", all, place())
        graph.repository.contacts.value = emptyList()
        compose.waitForIdle()
        assertEquals("nobody", all, place())
    }

    @Test fun `a person's message opens the chat and their name opens the editor`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.onNodeWithText("match at 7, don't be late this time").performClick()
        compose.waitForIdle()
        assertEquals(listOf("key-3"), graph.opened)
        compose.tapLabel("Edit Rahul")
        compose.field("Name").assertExists()
    }

    @Test fun `home claims no guard while Android is not listening`() {
        val graph = Demo.graph()
        graph.access.current = AccessStatus(true, false, true, true)
        compose.launch(graph)
        compose.onNodeWithText("Everyone can reach you").assertIsDisplayed()
        compose.onNodeWithText("The guard stopped").assertIsDisplayed()
        compose.onNodeWithContentDescription("Guard").assertDoesNotExist()
        compose.onNodeWithText("Fix").assertIsDisplayed()
    }

    @Test fun `contacts access is asked for only when someone is linked by number`() {
        val graph = Demo.graph()
        graph.access.current = AccessStatus(true, true, true, true, contacts = false)
        graph.repository.contacts.value = listOf(Demo.aman)
        compose.launch(graph)
        compose.onNodeWithText("Numbers can't be matched").assertDoesNotExist()
        graph.repository.contacts.value = listOf(Demo.rahul)
        compose.waitForIdle()
        compose.onNodeWithText("Numbers can't be matched").assertIsDisplayed()
        compose.tap("Fix")
        compose.onNodeWithText("People linked by phone number can't be matched until Contacts is allowed.").assertExists()
        compose.onNodeWithText("Allow contacts").assertExists()
    }

    @Test fun `notifications are asked for only when someone is private and something may show`() {
        val graph = Demo.graph()
        graph.access.current = AccessStatus(true, true, true, true, notifications = false)
        compose.launch(graph)
        compose.onNodeWithText("Private messages can't show").assertIsDisplayed()
        graph.repository.settings.value = graph.repository.settings.value.copy(privateInShade = false, privateOnLock = false)
        compose.waitForIdle()
        compose.onNodeWithText("Private messages can't show").assertDoesNotExist()
        graph.repository.settings.value = graph.repository.settings.value.copy(privateInShade = true)
        compose.waitForIdle()
        compose.tap("Fix")
        compose.onNodeWithText("Allow notifications").assertExists()
    }

    @Test fun `the count in the shade opens that person, behind the lock`() {
        val graph = Demo.graph()
        graph.repository.contacts.value += Contact(5, "Zoya", tier = Tier.PRIVATE)
        graph.repository.stored.value += Demo.messages[0].copy(id = 90, box = Box.VAULT, contactId = 5, text = "only from zoya")
        val asked = MutableStateFlow<Long?>(5)
        val vault = FakeVault()
        compose.show { NotifGuardApp(graph, vault, asked) { _, _, _, _ -> } }
        compose.onNodeWithText("only from zoya").assertDoesNotExist()
        vault.succeeds = true
        vault.unlock {}
        compose.waitForIdle()
        compose.onNodeWithText("only from zoya").assertExists()
        assertEquals(null, asked.value)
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

    @Test fun `settings changes are saved`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.tapLabel("Settings tab")
        compose.tap("Move to the Quiet box")
        compose.tap("App by app", scroll = true)
        val settings = { graph.repository.settings.value }
        openRest()
        compose.scrollToLabel("PhonePe: Sound")
        compose.tapLabel("PhonePe: Sound")
        assertEquals(AppWay.SOUND, settings().way("com.phonepe.app"))
        compose.onNodeWithContentDescription("PhonePe: Sound").assertIsSelected()
        compose.tapLabel("PhonePe: Shade")
        assertEquals(AppWay.SHADE, settings().way("com.phonepe.app"))
        compose.onNodeWithContentDescription("PhonePe: Sound").assertIsNotSelected()
        compose.scrollToLabel("Gmail: Shade")
        // Email stays, and the rest went along with everyone else.
        compose.onNodeWithContentDescription("Gmail: Shade").assertIsSelected()
        compose.onNodeWithContentDescription("Instagram: Quiet box").assertIsSelected()
        assertEquals("TUCK_AWAY", graph.repository.settings.value.othersMode.name)
    }

    @Test fun `debug entries can be read and cleared`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.tapLabel("Settings tab")
        compose.tap("Debug log", scroll = true)
        compose.onNodeWithText("From a chat that can reach you").assertIsDisplayed()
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
        compose.onNodeWithText("The guard can't work").assertIsDisplayed()
    }

    @Test fun `what to do when Android refuses access shows only after trying`() {
        val graph = Demo.graph()
        graph.repository.settings.value = graph.repository.settings.value.copy(setupDone = false)
        graph.access.current = AccessStatus(false, false, false, false)
        compose.launch(graph)
        compose.tap("Set it up", scroll = true)
        compose.onNodeWithText("Allow restricted settings", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Open App info").assertDoesNotExist()
        compose.tap("Allow access")
        compose.onNodeWithText("Allow restricted settings", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Open App info").assertIsDisplayed()
    }

    @Test fun `a moved app stays put until the search changes`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.tapLabel("Settings tab")
        compose.tap("App by app", scroll = true)
        fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y
        openRest()
        compose.scrollToLabel("Uber: Sound")
        fun socket() = compose.onNodeWithContentDescription("PhonePe: Sound").fetchSemanticsNode().positionInRoot.y
        val before = socket()
        compose.tapLabel("PhonePe: Quiet box")
        assertEquals(before, socket(), 0.5f)
        // It has left the bundle, and is still there when the bundle is closed again.
        compose.scrollToLabel("PhonePe: Sound")
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("2 go with everyone else"))
        compose.tap("Every other app")
        compose.scrollToLabel("PhonePe: Sound")
        compose.onNodeWithText("Uber").assertDoesNotExist()
        compose.scrollToLabel("Search apps")
        compose.onNodeWithContentDescription("Search apps").performTextInput("p")
        compose.waitForIdle()
        assertTrue(top("PhonePe") > top("Moved by you"))
        compose.onNodeWithText("Every other app").assertDoesNotExist()
    }

    @Test fun `an app shows who is kept there, and never the private one`() {
        compose.launch(Demo.graph())
        compose.tapLabel("Settings tab")
        compose.tap("App by app", scroll = true)
        compose.onNodeWithText("3 can reach you").assertIsDisplayed()
        compose.tap("WhatsApp")
        compose.onNodeWithText("College Gang").assertExists()
        assertNoSecret()
    }

    @Test fun `an app can go back to everyone else, and is not pinned by being put where it was`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.tapLabel("Settings tab")
        compose.tap("App by app", scroll = true)
        val settings = { graph.repository.settings.value }
        compose.tapLabel("Instagram: Quiet box")
        assertTrue(settings().moved("com.instagram.android"))
        compose.tap("Instagram")
        compose.tap("Put it back")
        assertFalse(settings().moved("com.instagram.android"))
        compose.onNodeWithText("Put it back").assertDoesNotExist()
        compose.tapLabel("Everyone else: Quiet box")
        assertEquals("TUCK_AWAY", settings().othersMode.name)
        compose.onNodeWithContentDescription("Instagram: Quiet box").assertIsSelected()
        compose.onNodeWithContentDescription("Gmail: Shade").assertIsSelected()
    }

    @Test fun `keeping someone starts from that app's chats`() {
        compose.launch(Demo.graph())
        compose.tapLabel("Settings tab")
        compose.tap("App by app", scroll = true)
        compose.tap("Instagram")
        compose.tap("From the recent chats in Instagram")
        compose.onNodeWithText("ishita.draws").assertExists()
        compose.onNodeWithText("Hostel B Wing").assertDoesNotExist()
        compose.tap("ishita.draws")
        compose.tap("Link 1 chat")
        compose.onNodeWithText("Recent chats").assertDoesNotExist()
        compose.onNodeWithText("Save").assertExists()
    }

    @Test fun `setup names the open step that matters most`() {
        assertEquals("The guard can't work until notification access is allowed.", openStepLine(false, false, false, false))
        assertEquals("Banners won't show until this app may show over others.", openStepLine(true, false, false, false))
        assertEquals("The phone may stop the guard until its battery use is unrestricted.", openStepLine(true, true, false, false))
        assertEquals("Samsung may stop the guard until NotifGuard is on its never sleeping list.", openStepLine(true, true, true, false))
        assertEquals(null, openStepLine(true, true, true, true))
    }

    @Test fun `setup says ready once nothing is open`() {
        val graph = Demo.graph()
        graph.repository.settings.value = graph.repository.settings.value.copy(setupDone = false)
        compose.launch(graph)
        compose.tap("Set it up", scroll = true)
        compose.onNodeWithText("Ready to guard").assertIsDisplayed()
        compose.tap("I've added it", scroll = true)
        compose.onNodeWithText("never sleeping list", substring = true).assertDoesNotExist()
    }

    @Test fun `filters for the private contact`() {
        val contacts = listOf(Demo.rahul, Demo.private)
        val inbox = discreet(Demo.messages.filter { it.box == Box.INBOX } + Demo.messages.filter { it.box == Box.VAULT }, contacts)
        assertTrue(inbox.none { it.senderName == Demo.PRIVATE_NAME || it.contactId == 4L })
        val inGroup = Demo.messages[1].copy(senderName = Demo.PRIVATE_NAME)
        assertEquals("Someone", discreet(listOf(inGroup), contacts).single().senderName)
        assertEquals(3, discreetLog(Demo.log, contacts).size)
    }
}
