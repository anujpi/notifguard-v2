package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.SeenSender
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.data.RoomGuardRepository
import com.anuj.notifguard.data.StoredMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class HomeLoadingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun count(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    private fun launch(source: GuardRepository) {
        val graph = object : AppGraph by FakeGraph() {
            override val repository = source
        }
        compose.show { com.anuj.notifguard.ui.NotifGuardApp(graph, FakeVault()) { _, _, _, _ -> } }
    }

    @Test fun `opening with thousands of messages opens only a few`() = openingOpensFew(unheard = false)

    @Test fun `somebody not heard from costs only the rows around a likely chat`() = openingOpensFew(unheard = true)

    private fun openingOpensFew(unheard: Boolean) {
        val crypto = WatchedCrypto()
        val repository = RoomGuardRepository(ApplicationProvider.getApplicationContext(), crypto, CoroutineScope(Dispatchers.IO))
        runBlocking {
            repository.awaitReady()
            repository.updateSettings { it.copy(setupDone = true) }
            val people = listOf(repository.saveContact(RAHUL), repository.saveContact(RAHUL.copy(name = "Aman", handles = emptyList())))
            fun message(i: Int, box: Box, contact: Long?) = StoredMessage(0, box, contact, "com.whatsapp", null, "A", "m$i", i.toLong(), false, "k")
            repository.addMessages((1..2000).map { message(it, Box.INBOX, people[it % 2]) })
            repository.addMessages((2001..3000).map { message(it, Box.QUIET, null) })
            if (unheard) {
                repository.saveContact(Contact(name = "Neha", handles = listOf(Handle("com.whatsapp", HandleType.NAME, "Neha Rao"))))
                // Nowhere in the box: the worst it can do is look and not find.
                val handles = listOf(Handle("com.whatsapp", HandleType.NAME, "Neha R"))
                repository.recordSeen(SeenSender(0, "com.whatsapp", "Neha R", false, handles, 2500))
            }
        }
        crypto.opened.set(0)
        launch(repository)
        compose.waitUntil(10_000) { count("m2000") > 0 }
        compose.waitForIdle()
        // The lookups run behind the page.
        if (unheard) Thread.sleep(1_000)
        compose.waitForIdle()
        assertEquals(0, count("No messages yet"))
        assertTrue("${crypto.opened.get()} opened", crypto.opened.get() <= 30)
        // The box was looked into, and only around when that chat wrote.
        if (unheard) assertTrue("${crypto.opened.get()} opened", crypto.opened.get() > 20)
    }

    @Test fun `nothing is said of messages before they are read`() {
        val fake = Demo.graph().repository
        launch(object : GuardRepository by fake {
            override fun latest(box: Box): Flow<List<StoredMessage>> = emptyFlow()
        })
        assertEquals(0, count("No messages yet"))
    }
}
