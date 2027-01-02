package com.anuj.notifguard

import android.app.NotificationManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.service.DamagedNote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class DamagedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun damaged(graph: FakeGraph) = graph.apply {
        repository.damaged.value = true
        repository.locked.value = true
    }

    private fun count(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    @Test fun `Home says it is damaged and doesn't pass for a fresh app`() {
        compose.launch(damaged(FakeGraph()))
        compose.onNodeWithText("What NotifGuard saved is damaged").assertIsDisplayed()
        compose.onNodeWithText("Bring back from a file").assertIsDisplayed()
        compose.shot("damaged")
        assertEquals(0, count("Pick who can reach you"))
    }

    @Test fun `starting over asks first and then shows Home`() {
        val graph = damaged(FakeGraph())
        compose.launch(graph)
        compose.tap("Start over")
        compose.onNodeWithText("Keep").assertIsDisplayed()
        assertEquals(true, graph.repository.damaged.value)
        compose.onAllNodesWithText("Start over")[1].performClick()
        compose.waitForIdle()
        assertFalse(graph.repository.damaged.value)
        compose.onNodeWithText("Pick who can reach you").assertIsDisplayed()
    }

    @Test fun `bringing back from a file is one tap away`() {
        compose.launch(damaged(FakeGraph()))
        compose.tap("Bring back from a file")
        assertEquals(0, count("is damaged"))
    }

    @Test fun `a notification says so, naming nobody, and goes with the damage`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val graph = damaged(Demo.graph())
        val scope = CoroutineScope(Dispatchers.Unconfined)
        scope.launch { DamagedNote(context, graph.repository).follow() }
        val shown = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
        assertEquals(1, shown.size)
        val words = shown.single().extras.let { "${it.getCharSequence("android.title")} ${it.getCharSequence("android.text")}" }
        assertFalse("Priya" in words)
        graph.repository.damaged.value = false
        assertEquals(0, shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.size)
        scope.cancel()
    }
}
