package com.anuj.notifguard

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What Home and setup say while the listener is binding, once that has failed, and when it comes after all. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class AccessFlowTest {
    @get:Rule val compose = createComposeRule()

    private val connected = AccessStatus(notificationAccess = true, listenerConnected = true, overlay = true, unrestrictedBattery = true)
    private val connecting = connected.copy(listenerConnected = false, connecting = true)
    private val gaveUp = connected.copy(listenerConnected = false)

    private fun graph(status: AccessStatus) = Demo.graph().apply { access.current = status }

    private fun now(graph: FakeGraph, status: AccessStatus) {
        graph.access.current = status
        compose.runOnIdle { graph.access.changes.tryEmit(Unit) }
        compose.waitForIdle()
    }

    private fun assertGuarding() {
        compose.onNodeWithText("3 chats can reach you").assertIsDisplayed()
        compose.onNodeWithContentDescription("Guard").assertIsDisplayed()
        compose.onNodeWithText("The guard stopped").assertDoesNotExist()
    }

    private fun assertStopped() {
        compose.onNodeWithText("Everyone can reach you").assertIsDisplayed()
        compose.onNodeWithText("The guard stopped").assertIsDisplayed()
        compose.onNodeWithText("Android cut it off. $TURN_AGAIN").assertIsDisplayed()
        compose.onNodeWithContentDescription("Guard").assertDoesNotExist()
    }

    @Test fun `while it may still be binding Home says nothing`() {
        compose.show(width = 411f) { com.anuj.notifguard.ui.NotifGuardApp(graph(connecting), FakeVault()) { _, _, _, _ -> } }
        assertGuarding()
        compose.shot("home-connecting")
    }

    @Test fun `giving up says so, another check changes nothing, and connecting turns it green with no resume`() {
        val graph = graph(connecting)
        compose.show(width = 411f) { com.anuj.notifguard.ui.NotifGuardApp(graph, FakeVault()) { _, _, _, _ -> } }
        assertGuarding()
        now(graph, gaveUp)
        assertStopped()
        compose.shot("home-stopped")
        // A later check leaves "working" false, so what Home reads is the same again.
        now(graph, gaveUp.copy())
        assertStopped()
        now(graph, connected)
        assertGuarding()
    }

    @Test fun `setup says it is connecting, and afterwards what to do`() {
        val graph = graph(connecting)
        graph.repository.settings.value = com.anuj.notifguard.core.GuardSettings()
        compose.launch(graph)
        compose.tap("Set it up", scroll = true)
        compose.onNodeWithText("Connecting…").assertExists()
        now(graph, gaveUp)
        compose.onNodeWithText("Android cut it off. $TURN_AGAIN").assertExists()
    }
}
