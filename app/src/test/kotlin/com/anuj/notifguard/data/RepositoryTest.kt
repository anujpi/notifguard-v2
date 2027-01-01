package com.anuj.notifguard.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.FakeCrypto
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.RawNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RepositoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(Dispatchers.IO)
    private val key = ByteArray(32) { it.toByte() }

    private fun open(crypto: Crypto = FakeCrypto(key)) =
        RoomGuardRepository(context, crypto, scope).also { runBlocking { it.awaitReady() } }

    private fun message(i: Int, box: Box) = StoredMessage(
        0, box, 1, "com.whatsapp", null, "A", "m$i", i.toLong(), false, "k",
    )

    @Test
    fun `contacts and settings survive a restart`() = runBlocking {
        val first = open()
        val id = first.saveContact(PRIYA)
        first.saveContact(RAHUL)
        first.saveContact(PRIYA.copy(id = id, symbol = "🌙"))
        first.updateSettings { it.copy(guardOn = false, allowedPackages = setOf("a")) }
        first.close()
        val second = open()
        assertEquals(2, second.contacts.value.size)
        assertEquals(PRIYA.copy(id = id, symbol = "🌙"), second.contacts.value.first())
        assertEquals(GuardSettings(guardOn = false, allowedPackages = setOf("a")), second.settings.value)
    }

    @Test
    fun `a lost key skips rows instead of crashing`() = runBlocking {
        open().apply {
            saveContact(PRIYA)
            addMessages(listOf(message(1, Box.VAULT)))
            close()
        }
        val other = open(FakeCrypto())
        assertTrue(other.contacts.value.isEmpty())
        assertTrue(other.messages(Box.VAULT).first().isEmpty())
        assertNull(FakeCrypto().decrypt(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `a key that comes late still brings the contacts back`() = runBlocking {
        open().apply {
            saveContact(PRIYA)
            close()
        }
        var refusals = 3
        val late = open(AesCrypto { if (refusals-- > 0) null else key })
        assertEquals(listOf(PRIYA.name), late.contacts.value.map { it.name })
    }

    @Test
    fun `a save still lands when the screen that asked for it goes away`() = runBlocking {
        val repository = open()
        launch(start = CoroutineStart.UNDISPATCHED) { repository.saveContact(PRIYA) }.cancelAndJoin()
        assertEquals(listOf(PRIYA.name), repository.contacts.value.map { it.name })
    }

    @Test
    fun `messages dedupe, sort newest first, cap, mark read and clear`() = runBlocking {
        val repository = open()
        repository.addMessages((1..1005).map { message(it, Box.QUIET) })
        repository.addMessages(listOf(message(1005, Box.QUIET)))
        val quiet = repository.messages(Box.QUIET).first()
        assertEquals(RoomGuardRepository.QUIET_CAP, quiet.size)
        assertEquals("m1005", quiet.first().text)
        assertEquals("m6", quiet.last().text)
        assertEquals(1000, repository.unreadCount(Box.QUIET).first())
        repository.markRead(Box.QUIET, contactId = 2)
        assertEquals(1000, repository.unreadCount(Box.QUIET).first())
        repository.markRead(Box.QUIET)
        assertEquals(0, repository.unreadCount(Box.QUIET).first())
        repository.clear(Box.QUIET)
        assertTrue(repository.messages(Box.QUIET).first().isEmpty())
    }

    @Test
    fun `seen senders merge and the debug log is capped`() = runBlocking {
        val repository = open()
        val sender = SeenSender(0, "com.whatsapp", "Aman", false, emptyList(), 1)
        repository.recordSeen(sender)
        repository.recordSeen(sender.copy(displayName = "aman", lastSeen = 2))
        assertEquals(1, repository.seenSenders().first().size)
        repeat(205) { repository.logRaw(RawNotification("k$it", "p"), "r") }
        val log = repository.debugLog().first()
        assertEquals(200, log.size)
        assertEquals("k204", log.first().raw.key)
        repository.clearDebugLog()
        assertTrue(repository.debugLog().first().isEmpty())
    }

    @Test
    fun `clearing one person leaves the others`() = runBlocking {
        val repository = open()
        repository.addMessages(listOf(message(1, Box.VAULT), message(2, Box.VAULT).copy(contactId = 2)))
        repository.clear(Box.VAULT, 1)
        assertEquals(listOf(2L), repository.messages(Box.VAULT).first().map { it.contactId })
    }
}
