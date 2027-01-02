package com.anuj.notifguard.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.FakeCrypto
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DuesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val repository = RoomGuardRepository(context, FakeCrypto(), CoroutineScope(Dispatchers.IO))
        .also { runBlocking { it.awaitReady() } }
    private val now = System.currentTimeMillis()

    private fun message(text: String, box: Box = Box.INBOX, at: Long = now, group: String? = "CSE B", sender: String = "Sneha", contactId: Long? = null) =
        StoredMessage(0, box, contactId, "com.whatsapp", group, sender, text, at, false, "k")

    private suspend fun add(vararg messages: StoredMessage) = repository.addMessages(messages.toList())
    private suspend fun dues() = repository.dues.all().first()

    @Test
    fun `a date is kept from the Inbox and the Quiet box, never from the vault`() = runBlocking {
        add(message("Test tomorrow"), message("Fees due tomorrow", Box.QUIET), message("Exam tomorrow", Box.VAULT), message("see you tomorrow"))
        add(message("quiz tomorrow").copy(mine = true))
        assertEquals(setOf("Test tomorrow", "Fees due tomorrow"), dues().map { it.text }.toSet())
        assertTrue(dues().all { it.due != null && it.allDay })
    }

    @Test
    fun `a message naming somebody private gives no date`() = runBlocking {
        repository.saveContact(PRIYA)
        add(message("ask ${PRIYA.name} about the test tomorrow"))
        assertTrue(dues().isEmpty())
    }

    @Test
    fun `nothing is taken out while it is off`() = runBlocking {
        repository.updateSettings { it.copy(dueDates = false) }
        add(message("Test tomorrow"))
        assertTrue(dues().isEmpty())
    }

    @Test
    fun `a later cancellation in the same chat marks it changed`() = runBlocking {
        add(message("Test tomorrow", at = now - 60_000), message("Fees due tomorrow", at = now - 50_000), message("Test tomorrow", at = now - 40_000, group = "Other"))
        add(message("test is cancelled", sender = "Karan"))
        val changed = dues().associate { (it.groupName to it.text) to it.changed }
        assertEquals(mapOf(("CSE B" to "Test tomorrow") to true, ("CSE B" to "Fees due tomorrow") to false, ("Other" to "Test tomorrow") to false), changed)
    }

    @Test
    fun `a postponed exam is changed and the new date is due`() = runBlocking {
        add(message("Exam tomorrow", at = now - 60_000))
        add(message("Exam postponed to day after tomorrow"))
        assertEquals(listOf(true, false), dues().map { it.changed })
    }

    @Test
    fun `what is to come survives trimming and clearing, until dropped`() = runBlocking {
        add(message("Test tomorrow", Box.QUIET, at = now - 100_000), message("plain words", Box.QUIET))
        repository.clear(Box.QUIET)
        assertEquals(listOf("Test tomorrow"), repository.messages(Box.QUIET).first().map { it.text })
        add(*Array(RoomGuardRepository.QUIET_CAP) { message("m$it", Box.QUIET, at = now + it) })
        assertTrue(repository.messages(Box.QUIET).first().any { it.text == "Test tomorrow" })
        repository.dues.drop(dues().single().id)
        repository.clear(Box.QUIET)
        assertTrue(repository.messages(Box.QUIET).first().isEmpty())
    }

    @Test
    fun `what moves to the vault is due no more, and clears`() = runBlocking {
        add(message("Test tomorrow", group = null, sender = PRIYA.name))
        val id = dues().single().id
        repository.saveContact(PRIYA)
        assertTrue(dues().isEmpty())
        assertFalse(repository.dues.remind(id, now + 60_000))
        repository.clear(Box.VAULT)
        assertTrue(repository.messages(Box.VAULT).first().isEmpty())
    }

    @Test
    fun `a reminder of any message, and of shared text, until it has been said`() = runBlocking {
        add(message("no date here", contactId = repository.saveContact(RAHUL)))
        val id = repository.messages(Box.INBOX).first().single().id
        assertTrue(repository.dues.remind(id, now + 60_000))
        assertTrue(repository.dues.note("  buy a chart sheet  ", now + 30_000))
        assertEquals(listOf(NOTE to "buy a chart sheet", "INBOX" to "no date here"), dues().map { it.box to it.text })
        repository.dues.reminded(dues().first().id)
        repository.dues.reminded(id)
        assertTrue(dues().isEmpty())
        assertEquals(listOf("no date here"), repository.messages(Box.INBOX).first().map { it.text })
    }
}
