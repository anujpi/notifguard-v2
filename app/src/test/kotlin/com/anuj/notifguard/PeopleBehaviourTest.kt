package com.anuj.notifguard

import com.anuj.notifguard.core.BannerStyle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.filter
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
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
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.core.PrivateReveal
import com.anuj.notifguard.ui.components.closed
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.ui.screens.firstGrapheme
import com.anuj.notifguard.ui.screens.nextAura
import com.anuj.notifguard.ui.screens.usualApps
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
        compose.addByHand()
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
        compose.addByHand()
        compose.field("Name").performTextInput("Dev")
        // Save stays found as "Save", can't be pressed, and says what is missing, as does the chats section.
        compose.onNodeWithContentDescription("Save").assertIsNotEnabled().assert(says("Link a chat")).performClick()
        compose.onNodeWithText("The guard can't tell it's them yet").assertIsDisplayed()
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
        compose.field("Name").performTextInput("x")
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
        compose.field("Name").assertExists()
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
        compose.addByHand()
        compose.tap("Private")
        assertTrue(secure())
        compose.tapLabel("Back")
        compose.tap("Discard")
        assertFalse(secure())
    }

    @Test fun `somebody no longer private is told where their messages go`() {
        val graph = Demo.graph()
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        compose.tap("Edit")
        compose.tap("Person")
        compose.tap("Save")
        compose.onNodeWithText("Their saved messages move to the Inbox").assertIsDisplayed()
        fun tier() = graph.repository.contacts.value.single { it.name == Demo.PRIVATE_NAME }.tier
        compose.tap("Keep")
        assertEquals(Tier.PRIVATE, tier())
        compose.tap("Save")
        compose.tap("Move")
        assertEquals(Tier.PICKED, tier())
        assertEquals(0, graph.repository.stored.value.count { it.box == Box.VAULT })
    }

    @Test fun `erasing a private person's messages asks first`() {
        val graph = Demo.graph()
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        fun kept() = graph.repository.stored.value.count { it.box == Box.VAULT }
        val before = kept()
        compose.tap("Erase messages")
        compose.tap("Keep")
        assertEquals(before, kept())
        compose.tap("Erase messages")
        compose.tap("Erase")
        assertEquals(0, kept())
        compose.onNodeWithText("Nothing yet").assertIsDisplayed()
        assertEquals(0, count("Erase messages"))
    }

    @Test fun `a second private person can be added`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.addByHand()
        compose.tap("Private")
        // The symbol picker offers every emoji, so only the name is meaningful here.
        assertEquals(0, count("Priya"))
        compose.field("Name").performTextInput("Zoya")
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
        compose.addByHand()
        compose.onNodeWithContentDescription("Save").assertIsNotEnabled().assert(says("Link a recent chat, or add a name and a chat"))
        compose.onNodeWithText("To save, link a recent chat, or add a name and a chat").assertIsDisplayed()
        compose.onNodeWithText("Type a name").assertIsDisplayed()
        compose.tapLabel("Back")
        compose.tapLabel("Edit Rahul")
        compose.onNodeWithContentDescription("Save").assertDoesNotExist()
        compose.field("Name").performTextInput("x")
        compose.onNodeWithContentDescription("Save").assertIsEnabled()
    }

    @Test fun `closed lines say what is set and open one at a time`() {
        compose.launch(Demo.graph())
        compose.tapLabel("Edit Aman")
        fun line(title: String) = compose.onNodeWithText(title)
        line("When they write").assert(says("Collapsed") and hasText("Phone's sound, double buzz"))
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
        listOf("Wind", "Draw", "Marble", "Cat", "Sloth", "Play it at the top").forEach { compose.onNodeWithText(it).assertExists() }
        compose.tap("Sloth", scroll = true)
        compose.tap("Play it at the top", scroll = true)
        val shown = graph.shown.last() as Banner.Private
        assertEquals(PrivateStyle.SLOTH, shown.contact.privateStyle)
        assertTrue(shown.sample)
        compose.tap("When they write", scroll = true)
        compose.onNodeWithText("Only vibration, unless you pick a sound.").assertExists()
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

    @Test fun `delete can be scrolled clear of the navigation bar`() {
        compose.launch(Demo.graph())
        compose.tapLabel("Edit Aman")
        compose.onNodeWithText("Delete").performScrollTo()
        val bottom = compose.onNodeWithText("Delete").getUnclippedBoundsInRoot().bottom
        assertTrue("Delete ends at $bottom", bottom <= 809.dp)
    }

    private fun top(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true)
        .filter(!hasAnyAncestor(isSelectable())).onFirst().getUnclippedBoundsInRoot().top

    private fun bounds(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()

    private fun title() = compose.onNode(hasText("Inbox") and isHeading(), useUnmergedTree = true).getUnclippedBoundsInRoot()

    @Test fun `the inbox starts near the top, 4 from a name to its message and 28 to the next name`() {
        compose.launch(Demo.graph())
        compose.tapLabel("Inbox tab")
        assertEquals(56f, title().top.value, 1f)
        assertTrue(top("Rahul") <= 230.dp)
        val name = compose.onAllNodesWithText("Rahul", useUnmergedTree = true).filter(!hasAnyAncestor(isSelectable())).onFirst().getUnclippedBoundsInRoot()
        val message = bounds("bro are you coming to the library or should I keep the seat")
        assertEquals(4f, (message.top - name.bottom).value, 1f)
        assertEquals(28f, (top("College Gang") - message.bottom).value, 1f)
    }

    @Test fun `the inbox title stays put with nobody picked or nothing to read`() {
        val graph = FakeGraph()
        compose.launch(graph)
        compose.tapLabel("Inbox tab")
        fun corner() = title().let { it.left to it.top }
        val bare = corner()
        graph.repository.contacts.value = Demo.graph().repository.contacts.value
        compose.waitForIdle()
        assertEquals(bare, corner())
        graph.repository.stored.value = Demo.messages
        compose.waitForIdle()
        assertEquals(bare, corner())
    }

    @Test fun `the usual app is the most frequent one, and the newest on a tie`() {
        fun from(id: Long, app: String, time: Long) = Demo.messages.first().copy(id = time, contactId = id, packageName = app, time = time)
        val usual = usualApps(listOf(from(1, "a", 1), from(1, "b", 2), from(1, "a", 3), from(2, "a", 1), from(2, "b", 2)))
        assertEquals(mapOf<Long?, String>(1L to "a", 2L to "b"), usual)
    }

    @Test fun `a new person gets the colour fewest people have`() {
        fun people(vararg auras: Aura) = auras.mapIndexed { i, a -> Contact(id = i + 1L, name = "n$i", aura = a) }
        assertEquals(Aura.entries[0], nextAura(emptyList()))
        assertEquals(Aura.entries[1], nextAura(people(Aura.entries[0])))
        // All taken once, the first twice: the second is the first of the fewest.
        assertEquals(Aura.entries[1], nextAura(people(*Aura.entries.toTypedArray(), Aura.entries[0])))
    }

    @Test fun `a typed symbol keeps one whole emoji`() {
        assertEquals("🌙", firstGrapheme("🌙⭐"))
        assertEquals(null, firstGrapheme("  "))
    }

    @Test fun `trying a private animation plays it, even where its words come at once`() {
        val graph = Demo.graph()
        graph.repository.settings.value = graph.repository.settings.value.copy(privateReveal = PrivateReveal.SHOW_MESSAGE)
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        compose.tap("Edit")
        compose.tap("On your screen", scroll = true)
        listOf("Plug in" to PrivateReveal.TAP_TO_PEEK, "Wind" to PrivateReveal.TAP_TO_PEEK, "Draw" to PrivateReveal.TAP_TO_PEEK, "Cat" to PrivateReveal.SHOW_MESSAGE)
            .forEach { (name, reveal) ->
                compose.onNode(hasText(name) and isSelectable()).performScrollTo().performClick()
                compose.tap("Play it at the top", scroll = true)
                assertEquals(name, reveal, (graph.shown.last() as Banner.Private).reveal)
            }
    }

    @Test fun `a number's hint waits until something is typed`() {
        compose.launch(Demo.graph())
        compose.addByHand()
        compose.tap("Type it in", scroll = true)
        compose.onNodeWithContentDescription("Name exactly as the app shows it").performTextInput("Sneha I")
        compose.tap("Number")
        compose.onNodeWithText("needs at least 7 digits", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Phone number").performTextInput("98")
        compose.waitForIdle()
        val hint = compose.onNodeWithText("needs at least 7 digits", substring = true, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val note = compose.onNodeWithText("WhatsApp hides numbers", substring = true, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(note.top - hint.bottom >= 7.5.dp)
    }

    @Test fun `a cut name never leaves a bracket open`() {
        assertEquals("CSE Third Year 2027", closed("CSE Third Year 2027 (Section B,"))
        assertEquals("CSE (Section B)", closed("CSE (Section B)"))
        assertEquals("Section B", closed("(Section B"))
        assertEquals("Flat [2]", closed("Flat [2] (near the"))
        assertEquals("Hostel B", closed("Hostel B,"))
    }
}
