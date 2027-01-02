package com.anuj.notifguard

import android.content.ClipDescription
import android.content.ClipboardManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import com.anuj.notifguard.ui.screens.DebugDetailScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class LockedScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun count(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    @Test fun `Home says it can't read what it saved, and doesn't pass for empty`() {
        val graph = FakeGraph().apply { repository.locked.value = true }
        compose.launch(graph)
        compose.onNodeWithText("NotifGuard can't read what it saved").assertIsDisplayed()
        compose.onNodeWithText("Everyone can reach you").assertIsDisplayed()
        assertEquals(0, count("Pick who can reach you"))

        graph.repository.locked.value = false
        compose.waitForIdle()
        assertEquals(0, count("can't read"))
        compose.onNodeWithText("Pick who can reach you").assertIsDisplayed()
    }

    @Test fun `the editor does not pretend to save while locked`() {
        val graph = FakeGraph()
        compose.launch(graph)
        compose.tap("Add someone", scroll = true)
        compose.tap("Type it in")
        compose.field("Name").performTextInput("Neha")
        graph.repository.locked.value = true
        compose.waitForIdle()
        assertEquals(1, count("this can't be saved yet"))
        compose.onNodeWithContentDescription("Save").assertIsNotEnabled()
        assertTrue(graph.repository.contacts.value.isEmpty())
    }

    @Test fun `copied JSON is marked sensitive`() {
        val graph = Demo.graph()
        compose.show { DebugDetailScreen(graph, 1) {} }
        compose.tap("Copy JSON")
        val clip = compose.activity.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertTrue(clip.description.extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE))
    }
}
