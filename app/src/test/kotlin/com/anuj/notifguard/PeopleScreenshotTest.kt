package com.anuj.notifguard

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.data.Box
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The editor and its sheets, the Inbox and the vault. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class PeopleScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun scrollTo(text: String) {
        compose.onNodeWithText(text).performScrollTo()
    }

    @Test fun editorPerson() {
        compose.launch(Demo.graph())
        compose.tapLabel("Edit Aman")
        compose.shot("editor-1-person")
        compose.tap("Cord and symbol", scroll = true)
        compose.shot("editor-2-identities")
        scrollTo("Ping me when they write in groups too")
        compose.shot("editor-17-picker")
        compose.tap("When they write", scroll = true)
        compose.shot("editor-3-pings")
        scrollTo("Delete")
        repeat(2) { compose.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.2f) } }
        compose.waitForIdle()
        compose.shot("editor-4-bottom")
        compose.tap("Delete")
        compose.shot("editor-5-delete")
    }

    @Test fun editorManyChats() {
        compose.launch(Demo.graph())
        compose.tapLabel("Edit Rahul")
        compose.shot("editor-13-four-chats")
        scrollTo("Ping me when they write in groups too")
        compose.shot("editor-14-four-chats-closed")
    }

    @Test fun editorHindi() {
        compose.launch(Demo.full())
        compose.tapLabel("Edit ${Demo.names[4]}", scroll = true)
        compose.shot("editor-15-hindi")
    }

    @Test fun editorNewLarge() {
        compose.launch(Demo.graph(), fontScale = 1.5f)
        compose.tapLabel("Add someone", scroll = true)
        compose.onNodeWithText("Type it in").performScrollTo()
        compose.shot("editor-16-new-large")
    }

    @Test fun editorNewAndSheets() {
        compose.launch(Demo.graph())
        compose.tapLabel("Add someone", scroll = true)
        compose.shot("editor-6-new")
        compose.tap("Link a recent chat", scroll = true)
        compose.shot("sheet-1-link")
        compose.tap("Sneha Iyer")
        compose.shot("sheet-2-link-ticked")
        compose.tap("Link 1 chat")
        compose.shot("editor-7-linked")
        compose.tap("Type it in", scroll = true)
        compose.shot("sheet-3-manual")
        compose.onNodeWithContentDescription("Name exactly as the app shows it").performTextInput("Sneha I")
        compose.shot("sheet-5-manual-filled")
        compose.tap("Number")
        compose.shot("sheet-4-number")
    }

    @Test fun editorPrivate() {
        val vault = FakeVault(succeeds = true)
        compose.launch(Demo.graph(), vault)
        compose.tapLabel("Open private messages", scroll = true)
        compose.tap("Edit")
        compose.shot("editor-8-private")
        compose.tap("On your screen", scroll = true)
        compose.shot("editor-9-private-animation")
        compose.tap("Cat", scroll = true)
        compose.mainClock.advanceTimeBy(3_500)
        compose.onNodeWithText("Play it at the top").performScrollTo()
        compose.shot("editor-11-private-cat")
    }

    @Test fun editorAnimation() {
        compose.launch(Demo.graph())
        compose.tapLabel("Edit Aman")
        compose.tap("On your screen", scroll = true)
        compose.tap("Cat", scroll = true)
        compose.mainClock.advanceTimeBy(2_500)
        compose.onNodeWithText("Play it at the top").performScrollTo()
        compose.shot("editor-10-animation")
    }

    @Test fun inbox() {
        compose.launch(Demo.graph())
        compose.tapLabel("Inbox tab")
        compose.shot("inbox-1")
        compose.onAllNodesWithText("Rahul").onFirst().performClick()
        compose.shot("inbox-2-filtered")
    }

    @Test fun inboxEmpty() {
        compose.launch(FakeGraph())
        compose.tapLabel("Inbox tab")
        compose.shot("inbox-3-empty")
    }

    @Test fun vault() {
        compose.launch(Demo.graph())
        compose.tapLabel("Open private messages", scroll = true)
        compose.shot("vault-1-locked")
    }

    @Test fun vaultOpen() {
        compose.launch(Demo.graph(), FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        compose.shot("vault-2-open")
    }

    @Test fun vaultNoLock() {
        compose.launch(Demo.graph(), FakeVault(hasLock = false))
        compose.tapLabel("Open private messages", scroll = true)
        compose.shot("vault-3-no-screen-lock")
    }

    @Test fun editorLarge() {
        compose.launch(Demo.full(), fontScale = 1.5f)
        compose.tapLabel("Edit ${Demo.names[1]}")
        compose.shot("editor-10-long-name-large")
    }

    @Test fun inboxFull() {
        compose.launch(Demo.full())
        compose.tapLabel("Inbox tab")
        compose.shot("inbox-4-six")
    }

    @Test fun inboxLarge() {
        compose.launch(Demo.full(), fontScale = 1.5f)
        compose.tapLabel("Inbox tab")
        compose.shot("inbox-5-six-large")
    }

    @Test fun vaultLarge() {
        compose.launch(Demo.graph(), FakeVault(succeeds = true), fontScale = 1.5f)
        compose.tapLabel("Open private messages", scroll = true)
        compose.shot("vault-4-open-large")
    }

    /** Seven people: four lanes of their own and one shared. */
    @Test fun inboxSeven() {
        val graph = Demo.full()
        val extra = Demo.rahul.copy(id = 30, name = "Meera", aura = Aura.LIME)
        graph.repository.contacts.value += extra
        graph.repository.stored.value += Demo.messages.first().copy(id = 130, contactId = 30, senderName = "Meera", text = "see you at the canteen", time = System.currentTimeMillis() - 400 * 60_000L, read = true)
        compose.launch(graph)
        compose.tapLabel("Inbox tab")
        compose.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.15f) }
        compose.waitForIdle()
        compose.shot("inbox-7-seven")
        // The oldest writer has no lane of their own.
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("अनुष्का शर्मा"))
        compose.shot("inbox-10-hindi")
    }

    @Test fun inboxGreyLane() {
        compose.launch(Demo.full())
        compose.tapLabel("Inbox tab")
        val name = Demo.names[5]
        val chip = hasText(name.take(16), substring = true) and isSelectable()
        compose.onAllNodes(hasScrollToNodeAction())[1].performScrollToNode(chip)
        compose.onNode(chip).performClick()
        compose.waitForIdle()
        compose.shot("inbox-8-filtered-shared")
    }

    @Test fun inboxNobodyWrote() {
        val graph = Demo.graph()
        graph.repository.stored.value = emptyList()
        compose.launch(graph)
        compose.tapLabel("Inbox tab")
        compose.shot("inbox-9-lanes-empty")
    }

    @Test fun inboxScrolled() {
        compose.launch(Demo.graph())
        compose.tapLabel("Inbox tab")
        compose.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.3f) }
        compose.waitForIdle()
        compose.shot("inbox-6-scrolled")
    }

    @Test fun editorError() {
        compose.launch(Demo.graph(privateContact = false))
        compose.tapLabel("Add someone", scroll = true)
        compose.field("Name").performTextInput("Dev")
        compose.shot("editor-11-error")
    }

    @Test fun editorControlsLarge() {
        compose.launch(Demo.graph(), fontScale = 1.5f)
        compose.tapLabel("Edit Rahul")
        compose.tap("When they write", scroll = true)
        scrollTo("None")
        compose.shot("editor-12-large-controls")
    }

    @Test fun vaultEmpty() {
        val graph = Demo.graph()
        graph.repository.stored.value = Demo.messages.filter { it.box != Box.VAULT }
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        compose.shot("vault-5-empty")
    }

    /** More than a screenful opens at the newest. */
    @Test fun vaultLong() {
        val graph = Demo.graph()
        val words = listOf("reached home", "what did you eat", "ok but tell me how the viva went, all of it", "sending you the song in a minute")
        graph.repository.stored.value += List(16) { i ->
            Demo.messages.last().copy(id = 200L + i, text = words[i % 4], time = System.currentTimeMillis() - (30 + i * 47) * 60_000L)
        }
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        compose.onNodeWithText("call me when you're alone, I have to tell you something funny").assertIsDisplayed()
        compose.shot("vault-6-long")
    }

    @Test fun vaultSeveral() {
        val graph = Demo.graph()
        graph.repository.contacts.value += listOf(
            Demo.private.copy(id = 9, name = "Zoya", aura = Aura.GOLD, symbol = null),
            Demo.private.copy(id = 10, name = "Arjun Mehta", aura = Aura.OCEAN, symbol = "⭐"),
        )
        graph.repository.stored.value += Demo.messages.first { it.box == Box.VAULT }
            .copy(id = 30, contactId = 9, senderName = "Zoya", text = "reached home, don't tell anyone I left early", time = System.currentTimeMillis(), read = false)
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        compose.shot("vault-7-several")
    }
}
