package com.anuj.notifguard

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.data.RoomGuardRepository
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.screens.remindTimes
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class DueScreenTest {
    @get:Rule val compose = createComposeRule()

    private val real = RoomGuardRepository(ApplicationProvider.getApplicationContext(), FakeCrypto(), CoroutineScope(Dispatchers.IO))

    /** The real repository under the screens, as due dates live in its database. */
    private fun graph(text: String): Pair<AppGraph, FakeGraph> = runBlocking {
        real.awaitReady()
        real.updateSettings { it.copy(setupDone = true) }
        real.addMessages(listOf(StoredMessage(0, Box.INBOX, null, AppNames.WHATSAPP, "CSE B", "Sneha", text, System.currentTimeMillis(), true, "k1")))
        val fake = FakeGraph()
        object : AppGraph by fake {
            override val repository: GuardRepository = real
        } to fake
    }

    private fun open(graph: AppGraph) {
        compose.show { com.anuj.notifguard.ui.NotifGuardApp(graph, FakeVault()) { _, _, _, _ -> } }
        compose.tapLabel("Inbox tab")
    }

    private fun await(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun `the strip opens the chat and drops the date`() {
        val (graph, fake) = graph("Test tomorrow")
        open(graph)
        await("Due")
        compose.shot("due-1-strip")
        compose.onNodeWithText("Tomorrow").performClick()
        assertEquals(listOf("k1"), fake.opened)
        compose.onNodeWithContentDescription("Drop CSE B: Test tomorrow").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Due").fetchSemanticsNodes().isEmpty() }
        assertEquals(0, runBlocking { real.dues.all().first().size })
    }

    @Test fun `held down, a message can be reminded of`() {
        val (graph, fake) = graph("bring the charger")
        open(graph)
        await("bring the charger")
        compose.onNodeWithText("Sneha: bring the charger", substring = true, useUnmergedTree = true).performTouchInput { longClick() }
        await("Remind me")
        compose.onNodeWithText("Tomorrow morning").assertIsDisplayed()
        compose.shot("due-2-remind")
        compose.onNodeWithText("In 1 hour").performClick()
        compose.waitUntil(5_000) { runBlocking { real.dues.all().first().size == 1 } }
        // The hold was not a tap too.
        assertEquals(emptyList<String>(), fake.opened)
    }

    @Test fun `due dates can be switched off`() {
        val graph = FakeGraph()
        compose.launch(graph)
        compose.tapLabel("Settings tab")
        compose.tap("What else gets through", scroll = true)
        compose.tap("Due date reminders", scroll = true)
        assertEquals(false, graph.repository.settings.value.dueDates)
    }

    @Test fun `tonight is offered only while there is one left`() {
        fun labels(hour: Int) = remindTimes(LocalDateTime.of(2027, 3, 10, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), ZoneOffset.UTC).map { it.first }
        assertEquals(listOf("In 1 hour", "Tonight", "Tomorrow morning"), labels(14))
        assertEquals(listOf("In 1 hour", "Tomorrow morning"), labels(21))
    }
}
