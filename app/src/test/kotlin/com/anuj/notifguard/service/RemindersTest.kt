package com.anuj.notifguard.service

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.FakeCrypto
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.RoomGuardRepository
import com.anuj.notifguard.data.StoredMessage
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class RemindersTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val repository = RoomGuardRepository(context, FakeCrypto(), CoroutineScope(Dispatchers.IO))
        .also { runBlocking { it.awaitReady() } }

    /** Noon today; the exam is the day after tomorrow at 10. */
    private val sent = at(0, 12)
    private var now = sent
    private var armed: Long? = null
    private var pings = 0
    private val reminders = Reminders(context, repository, { pings++ }, { now }) { armed = it }

    private fun at(days: Long, hour: Int): Long =
        LocalDateTime.of(LocalDate.now().plusDays(days), java.time.LocalTime.of(hour, 0)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun add(text: String) = runBlocking {
        repository.addMessages(listOf(StoredMessage(0, Box.INBOX, null, "com.whatsapp", "CSE B", "Sneha", text, sent, false, "k")))
    }

    private fun tick(at: Long) = runBlocking {
        now = at
        reminders.tick()
    }

    private val posted get() = shadowOf(manager).allNotifications
    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private fun Notification.words() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

    @Test
    fun `said the evening before and two hours ahead, once each`() {
        add("Exam on day after tomorrow at 10 am")
        tick(sent)
        assertTrue(posted.isEmpty())
        assertEquals(at(1, 19), armed)
        tick(at(1, 19))
        tick(at(1, 19) + 60_000)
        assertEquals(listOf("Due tomorrow, 10:00 am"), posted.map { it.title() })
        assertEquals(1, pings)
        assertEquals(at(2, 8), armed)
        manager.cancelAll()
        tick(at(2, 8))
        assertEquals(listOf("Due today, 10:00 am"), posted.map { it.title() })
        assertNull(armed)
        assertEquals(2, pings)
    }

    @Test
    fun `the lock screen gets no words`() {
        add("Test tomorrow")
        tick(at(0, 19))
        val note = posted.single()
        assertEquals("CSE B: Test tomorrow", note.words())
        assertEquals(Notification.VISIBILITY_PRIVATE, note.visibility)
        assertEquals("Reminder", note.publicVersion.title())
        assertNull(note.publicVersion.words())
    }

    @Test
    fun `a time that had passed when it came is not made up for`() {
        add("Submit today by 1 pm")
        tick(sent)
        assertTrue(posted.isEmpty())
        assertNull(armed)
    }

    @Test
    fun `changed or switched off says nothing`() {
        add("Test tomorrow")
        add("test cancelled")
        tick(at(0, 19))
        assertTrue(posted.isEmpty())
        add("Quiz tomorrow")
        runBlocking { repository.updateSettings { it.copy(dueDates = false) } }
        tick(at(0, 19))
        assertTrue(posted.isEmpty())
    }

    @Test
    fun `a reminder is said when asked for, and taken down once it names somebody private`() {
        add("no date")
        runBlocking {
            repository.dues.note("ask ${PRIYA.name} for the notes", sent + 1000)
            repository.dues.note("buy a chart sheet", sent + 1000)
        }
        tick(sent)
        assertEquals(sent + 1000, armed)
        tick(sent + 2000)
        assertEquals(setOf("buy a chart sheet", "ask ${PRIYA.name} for the notes"), posted.map { it.words() }.toSet())
        assertNull(armed)
        runBlocking { repository.saveContact(PRIYA) }
        tick(sent + 3000)
        assertEquals(listOf("buy a chart sheet"), posted.map { it.words() })
    }

    @Test
    fun `somebody private by now is not named`() {
        add("Test tomorrow, ask ${PRIYA.name}")
        runBlocking {
            repository.dues.note("ask ${PRIYA.name} for the notes", sent + 1000)
            repository.saveContact(PRIYA)
        }
        tick(at(0, 19))
        val words = posted.map { it.words().orEmpty() }
        assertEquals(1, words.size)
        assertFalse(words.any { PRIYA.name in it })
    }
}
