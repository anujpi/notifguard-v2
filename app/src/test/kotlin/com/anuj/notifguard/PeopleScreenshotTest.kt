package com.anuj.notifguard

import androidx.compose.ui.test.assertIsDisplayed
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
        compose.tapLabel("Edit Rahul")
        compose.shot("editor-1-person")
        scrollTo("Cord colour")
        compose.shot("editor-2-identities")
        scrollTo("Ping me when they write in groups too")
        compose.shot("editor-3-pings")
        scrollTo("Delete")
        compose.shot("editor-4-bottom")
        compose.tap("Delete")
        compose.shot("editor-5-delete")
    }

    @Test fun editorNewAndSheets() {
        compose.launch(Demo.graph())
        compose.tapLabel("Add someone", scroll = true)
        compose.shot("editor-6-new")
        compose.tap("Link a recent chat", scroll = true)
        compose.shot("sheet-1-link")
        compose.tap("Sneha Iyer")
        compose.shot("sheet-2-link-ticked")
        compose.tap("Link 1")
        compose.shot("editor-7-linked")
        compose.tap("Type it in", scroll = true)
        compose.shot("sheet-3-manual")
    }

    @Test fun editorPrivate() {
        val vault = FakeVault(succeeds = true)
        compose.launch(Demo.graph(), vault)
        compose.tapLabel("Open private messages", scroll = true)
        compose.tap("Edit")
        compose.shot("editor-8-private")
        scrollTo("Play it at the top")
        compose.shot("editor-9-private-animation")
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
        compose.onNodeWithContentDescription("Name").performTextInput("Dev")
        compose.tap("Save")
        compose.shot("editor-11-error")
    }

    @Test fun editorControlsLarge() {
        compose.launch(Demo.graph(), fontScale = 1.5f)
        compose.tapLabel("Edit Rahul")
        scrollTo("Symbol")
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
}
