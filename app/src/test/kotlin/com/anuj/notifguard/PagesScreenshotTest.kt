package com.anuj.notifguard

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import com.anuj.notifguard.core.GuardSettings
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Editor, sheets, Inbox, vault, Settings and the pages behind it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class PagesScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun scrollTo(text: String) {
        compose.onNodeWithText(text).performScrollTo()
    }

    @Test fun editorPerson() {
        compose.launch(Demo.graph())
        compose.tapLabel("Edit Rahul")
        compose.shot("editor-1-person")
        scrollTo("Their light")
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
        compose.tap("Link from recent", scroll = true)
        compose.shot("sheet-1-link")
        compose.tap("Sneha Iyer")
        compose.shot("sheet-2-link-ticked")
        compose.tap("Link 1")
        compose.shot("editor-7-linked")
        compose.tap("Add by hand", scroll = true)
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

    @Test fun settings() {
        compose.launch(Demo.graph())
        compose.tapLabel("Settings tab")
        compose.shot("settings-1")
        scrollTo("Debug log")
        compose.shot("settings-2-bottom")
        compose.tap("Apps that may still ping", scroll = true)
        compose.shot("settings-3-apps")
    }

    @Test fun debug() {
        compose.launch(Demo.graph())
        compose.tapLabel("Settings tab")
        compose.tap("Debug log", scroll = true)
        compose.shot("debug-1-list")
        compose.tap("Rahul Sharma")
        compose.shot("debug-2-detail")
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

    @Test fun settingsLarge() {
        compose.launch(Demo.graph(), fontScale = 1.5f)
        compose.tapLabel("Settings tab")
        compose.shot("settings-4-large")
        compose.tap("Apps that may still ping", scroll = true)
        compose.shot("settings-5-apps-large")
    }

    @Test fun debugLarge() {
        compose.launch(Demo.graph(), fontScale = 1.5f)
        compose.tapLabel("Settings tab")
        compose.tap("Debug log", scroll = true)
        compose.shot("debug-3-large")
    }
}
