package com.anuj.notifguard.service

import android.app.Notification
import com.anuj.notifguard.Fake
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.data.SeenSender
import com.anuj.notifguard.data.StoredMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KeepingTest {

    private fun rig() = Rig(PRIYA, RAHUL) { it.copy(othersMode = OthersMode.TUCK_AWAY) }

    private class Flaky(private val inner: GuardRepository) : GuardRepository by inner {
        var failures = 0
        var tries = 0
        var seen = 0
        override suspend fun addMessages(messages: List<StoredMessage>) {
            tries++
            if (failures-- > 0) error("disk full")
            inner.addMessages(messages)
        }

        override suspend fun recordSeen(sender: SeenSender) {
            seen++
            inner.recordSeen(sender)
        }
    }

    private class Said : SaveNote {
        var up = false
        var times = 0
        override fun show() {
            up = true
            times++
        }

        override fun clear() {
            up = false
        }
    }

    @Test
    fun `a write that fails is tried again`() {
        val rig = rig()
        val flaky = Flaky(rig.repository).apply { failures = 2 }
        val said = Said()
        val processor = rig.newProcessor(flaky, saveNote = said)
        assertTrue(rig.post(Fake.dm("Random Uncle", "good morning"), through = processor))
        rig.box(Box.QUIET)
        runFlush(processor)
        assertEquals("good morning", rig.box(Box.QUIET).single().text)
        assertEquals(0, said.times)
    }

    @Test
    fun `when writes keep failing it says so once and stops tucking, but still hides`() {
        val rig = rig()
        val flaky = Flaky(rig.repository).apply { failures = Int.MAX_VALUE }
        val said = Said()
        val processor = rig.newProcessor(flaky, saveNote = said)
        rig.post(Fake.dm("Random Uncle", "one"), through = processor)
        runFlush(processor)
        assertEquals(4, flaky.tries)
        assertEquals(1, said.times)

        assertFalse(rig.post(Fake.dm("Other Uncle", "two"), through = processor))
        assertTrue("hiding goes on", rig.post(Fake.dm("Priya", "three", time = 7000), through = processor))
        runFlush(processor)
        assertEquals(1, said.times)
        assertEquals("one try each while it is failing", 6, flaky.tries)

        flaky.failures = 0
        rig.post(Fake.dm("Third Uncle", "four"), through = processor)
        runFlush(processor)
        assertFalse(said.up)
        assertTrue(rig.post(Fake.dm("Fourth Uncle", "five"), through = processor))
    }

    @Test
    fun `a notification with no words is not tucked away`() {
        val rig = rig()
        val blank = RawNotification(key = "k", packageName = "com.example.custom", postTime = 5000)
        assertFalse(rig.post(blank))
        assertTrue(rig.post(blank.copy(key = "k2", title = "Parcel")))
        assertEquals(listOf("Parcel"), rig.box(Box.QUIET).map { it.text })
    }

    @Test
    fun `it is queued for keeping before it is announced`() {
        val rig = rig()
        var queuedFirst = false
        val flaky = Flaky(rig.repository)
        lateinit var processor: GuardProcessor
        val pings = object : com.anuj.notifguard.PingPlayer {
            override fun ping(contact: com.anuj.notifguard.core.Contact) {
                runFlush(processor)
                queuedFirst = flaky.tries == 1
            }

            override fun pingDefault() = Unit
        }
        processor = rig.newProcessor(flaky, pings = pings)
        rig.post(Fake.dm("Rahul", "coming?"), through = processor)
        assertTrue(queuedFirst)
    }

    @Test
    fun `a busy chat is recorded as seen once in five minutes`() {
        val rig = rig()
        val flaky = Flaky(rig.repository)
        var now = 1_000L
        val processor = rig.newProcessor(flaky, clock = { now })
        fun write(text: String, at: Long) = rig.post(
            RawExtractor.extract(Fake.dm("Random Uncle", text, time = at)).copy(postTime = at), through = processor,
        )
        write("one", 1_000_000)
        write("two", 1_060_000)
        runFlush(processor)
        assertEquals(1, flaky.seen)
        write("three", 1_400_000)
        runFlush(processor)
        assertEquals(2, flaky.seen)
    }

    @Test
    fun `what was already in the shade is recorded as seen once, however often it is gone over`() {
        val rig = rig()
        val flaky = Flaky(rig.repository)
        val processor = rig.newProcessor(flaky)
        repeat(3) { rig.post(Fake.dm("Random Uncle", "good morning"), replay = true, through = processor) }
        runFlush(processor)
        assertEquals(1, flaky.seen)
    }

    /** A shade that fails for whoever reads it. */
    private class Broken(private val inner: FakeShade) : ShadeControl by inner {
        override fun cancel(key: String) = error("no: secret words")
    }

    private fun raw(name: String, pkg: String = AppNames.WHATSAPP) =
        RawExtractor.extract(Fake.dm(name, "hello")).copy(packageName = pkg)

    @Test
    fun `one that cannot be dealt with gets the default ping and the rest go on`() {
        val rig = Rig(RAHUL) { it.copy(othersMode = OthersMode.TUCK_AWAY) }
        var faults = 0
        val processor = rig.newProcessor(trace = { faults++ })
        processor.process(raw("Random Uncle"), Broken(rig.shade))
        assertEquals(listOf("default"), rig.pinged)
        assertEquals(1, faults)
    }

    @Test
    fun `one that might be private stays silent`() {
        val rig = rig()
        rig.newProcessor().process(raw("Priya"), Broken(rig.shade))
        assertTrue(rig.pinged.isEmpty())
    }

    @Test
    fun `a bad one does not stop those waiting behind it`() {
        val rig = rig()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val slow = object : GuardRepository by rig.repository {
            override suspend fun awaitReady() = gate.await()
        }
        val processor = rig.newProcessor(slow)
        processor.process(raw("Random Uncle"), Broken(rig.shade))
        rig.post(Fake.dm("Priya", "waiting"), through = processor)
        gate.complete(Unit)
        assertTrue(rig.shade.cancelled.isNotEmpty())
    }

    private fun runFlush(processor: GuardProcessor) = kotlinx.coroutines.runBlocking { processor.flush() }

    @Test
    fun `the note about saving names nobody and goes when saving works`() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        val note = AndroidSaveNote(app)
        note.show()
        val shown = org.robolectric.Shadows.shadowOf(manager).allNotifications.single()
        assertEquals("NotifGuard couldn't save a message", shown.extras.getString(Notification.EXTRA_TITLE))
        note.clear()
        assertTrue(org.robolectric.Shadows.shadowOf(manager).allNotifications.isEmpty())
    }
}
