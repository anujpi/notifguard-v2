package com.anuj.notifguard.service

import android.app.AlarmManager
import android.app.NotificationManager
import android.media.AudioManager
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.Fake
import com.anuj.notifguard.PingPlayer
import com.anuj.notifguard.COLLEGE
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.PingSound
import com.anuj.notifguard.core.PingVibration
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.overlay.Banner
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

private val NOON = LocalDateTime.of(2027, 1, 4, 12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
private const val MINUTE = 60_000L

@RunWith(RobolectricTestRunner::class)
class AgainTest {
    private val rahul = RAHUL.copy(againAfter = 10)
    private val aman = Contact(name = "Aman", againAfter = 5, handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Aman")))
    private var now = NOON
    private val alarms = mutableListOf<Long?>()

    private inner class Run(
        vararg contacts: Contact = arrayOf(rahul),
        pings: PingPlayer? = null,
        main: CoroutineScope = CoroutineScope(Dispatchers.Unconfined),
        debug: Boolean = false,
    ) {
        val rig = Rig(*contacts) { it.copy(debugLogging = debug) }
        val processor = if (pings == null) {
            rig.newProcessor(main = main, clock = { now }, alarm = { alarms += it })
        } else {
            rig.newProcessor(main = main, clock = { now }, alarm = { alarms += it }, pings = pings)
        }

        fun post(name: String = "Rahul", text: String = "coming?", replay: Boolean = false) =
            rig.post(Fake.dm(name, text, time = now), replay, processor)

        fun due(after: Long = 10 * MINUTE) {
            now += after
            runBlocking { processor.again.due() }
        }

        fun change(name: String = "Rahul", to: (Contact) -> Contact) = runBlocking {
            rig.repository.saveContact(to(rig.repository.contacts.value.first { it.name == name }))
        }

        fun inbox() = runBlocking {
            processor.flush()
            rig.box(Box.INBOX)
        }
    }

    @Test
    fun `plays once when due and not before`() {
        val run = Run()
        run.post()
        run.due(10 * MINUTE - 1)
        assertEquals(listOf("Rahul"), run.rig.pinged)
        run.due(1)
        run.due()
        assertEquals(listOf("Rahul", "Rahul"), run.rig.pinged)
        assertEquals(2, run.rig.banners.size)
        assertEquals("coming?", (run.rig.banners.last() as Banner.Person).text)
        // No second row for it.
        assertEquals(1, run.inbox().size)
        // The early look used up the alarm, so it was set once more.
        assertEquals(listOf(NOON + 10 * MINUTE, NOON + 10 * MINUTE, null), alarms)
    }

    @Test
    fun `a group member made private meanwhile isn't shown by the second ping`() {
        val run = Run(COLLEGE.copy(againAfter = 10))
        run.rig.post(Fake.whatsAppGroup("CSE B 2027", "Priya", "see you", time = now), through = run.processor)
        assertEquals(1, run.rig.banners.size)
        runBlocking { run.rig.repository.saveContact(PRIYA) }
        run.due()
        assertEquals(2, run.rig.pinged.size)
        assertEquals(1, run.rig.banners.size)
    }

    @Test
    fun `nobody who was not asked for is pinged again`() {
        val run = Run(RAHUL)
        run.post()
        run.due()
        assertEquals(1, run.rig.pinged.size)
        assertTrue(alarms.isEmpty())
    }

    private fun silent(run: Run) {
        run.due()
        assertEquals(1, run.rig.pinged.size)
        assertEquals(1, run.rig.banners.size)
    }

    @Test
    fun `not when the notification is gone`() {
        val run = Run()
        run.post()
        run.rig.shade.shown.clear()
        silent(run)
    }

    @Test
    fun `not when it was read in the Inbox`() {
        val run = Run()
        run.post()
        run.inbox()
        runBlocking { run.rig.repository.markRead(Box.INBOX) }
        silent(run)
    }

    @Test
    fun `not when he has answered`() {
        val run = Run()
        run.post()
        run.rig.post(Fake.whatsApp("Rahul", Fake.Line("Rahul", "coming?", NOON), Fake.Line(null, "yes", NOON + 1000)), through = run.processor)
        assertNull(alarms.last())
        silent(run)
    }

    @Test
    fun `not for somebody switched off, off at night, turned private or deleted`() {
        val hour = java.time.Instant.ofEpochMilli(NOON).atZone(ZoneId.systemDefault()).hour
        val changes = listOf<(Contact) -> Contact>(
            { it.switched(false) },
            { it.copy(nightFrom = hour, nightTo = hour + 2) },
            { it.copy(tier = Tier.PRIVATE) },
            { it.copy(againAfter = null) },
        )
        for (change in changes) {
            now = NOON
            val run = Run()
            run.post()
            run.change(to = change)
            silent(run)
            runBlocking { run.rig.repository.contacts.value.forEach { run.rig.repository.deleteContact(it.id) } }
        }
        now = NOON
        val run = Run()
        run.post()
        runBlocking { run.rig.repository.deleteContact(run.rig.repository.contacts.value.single().id) }
        silent(run)
    }

    @Test
    fun `not while the guard is off`() {
        val run = Run()
        run.post()
        runBlocking { run.rig.repository.updateSettings { it.guard(false) } }
        silent(run)
    }

    @Test
    fun `a new message starts the time over`() {
        val run = Run()
        run.post()
        now += 8 * MINUTE
        run.post(text = "hello?")
        run.due(2 * MINUTE)
        assertEquals(2, run.rig.pinged.size)
        run.due(8 * MINUTE)
        run.due()
        assertEquals(3, run.rig.pinged.size)
        assertEquals("hello?", (run.rig.banners.last() as Banner.Person).text)
    }

    @Test
    fun `two people wait each for their own time`() {
        val run = Run(rahul, aman)
        run.post()
        run.post("Aman", "match at 7")
        assertEquals(NOON + 5 * MINUTE, alarms.last())
        run.due(5 * MINUTE)
        assertEquals(listOf("Rahul", "Aman", "Aman"), run.rig.pinged)
        assertEquals(NOON + 10 * MINUTE, alarms.last())
        run.due(5 * MINUTE)
        assertEquals(listOf("Rahul", "Aman", "Aman", "Rahul"), run.rig.pinged)
        assertNull(alarms.last())
    }

    @Test
    fun `what was already there when the app started starts nothing`() {
        val run = Run()
        run.post(replay = true)
        run.due()
        assertTrue(run.rig.pinged.isEmpty())
        assertTrue(alarms.isEmpty())
    }

    private fun line(count: Int, at: Long) = Fake.sbn(
        AppNames.WHATSAPP,
        NotificationCompat.Builder(ApplicationProvider.getApplicationContext(), "individual_chat_defaults_21")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("WhatsApp").setContentText("$count messages from 4 chats")
            .setCategory("msg").setShortcutId("65500000000001@lid")
            .addPerson(Person.Builder().setName("Rahul").build())
            .build(),
        postTime = at,
    )

    @Test
    fun `whatsapp's line posted again with nothing new means something was read`() {
        val run = Run()
        run.rig.post(line(5, now), through = run.processor)
        run.rig.post(line(4, now + 20_000), through = run.processor)
        silent(run)
    }

    @Test
    fun `the line still waits when it is posted again at once, or only counts more`() {
        val run = Run()
        run.rig.post(line(5, now), through = run.processor)
        run.rig.post(line(5, now + 2_000), through = run.processor)
        // As when the app reconnects.
        run.rig.post(line(5, now + 2_000), replay = true, through = run.processor)
        run.due()
        assertEquals(2, run.rig.pinged.size)
    }

    @Test
    fun `the words that come right after the line take its place`() {
        val run = Run()
        run.rig.post(line(3, now), through = run.processor)
        run.rig.post(Fake.dm("Rahul", "hey", time = now), through = run.processor)
        run.due()
        assertEquals(2, run.rig.pinged.size)
        assertEquals("hey", (run.rig.banners.last() as Banner.Person).text)
    }

    @Test
    fun `a locked phone gives the sound and no banner`() {
        val run = Run()
        run.rig.locked = true
        run.post()
        run.due()
        assertEquals(2, run.rig.pinged.size)
        assertTrue(run.rig.banners.isEmpty())
    }

    @Test
    fun `no banner again with banners off`() {
        val run = Run()
        run.post()
        runBlocking { run.rig.repository.updateSettings { it.copy(bannersOn = false) } }
        run.due()
        assertEquals(2, run.rig.pinged.size)
        assertEquals(1, run.rig.banners.size)
    }

    @Test
    fun `silent mode and do not disturb hold for the second ping too`() {
        val context = RuntimeEnvironment.getApplication()
        val heard = mutableListOf<Any>()
        var elapsed = 10_000L
        val alerter = Alerter(
            context,
            object : AlertOutput {
                override fun sound(sound: PingSound) {
                    heard += sound
                }

                override fun vibrate(vibration: PingVibration) {
                    heard += vibration
                }
            },
            { elapsed.also { elapsed += 10_000 } },
        )
        val run = Run(pings = alerter)
        run.post()
        assertEquals(2, heard.size)
        context.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_SILENT
        run.due()
        assertEquals(2, heard.size)
        context.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_NORMAL
        run.post(text = "again")
        val notifications = context.getSystemService(NotificationManager::class.java)
        shadowOf(notifications).setNotificationPolicyAccessGranted(true)
        notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
        run.due()
        assertEquals(4, heard.size)
    }

    @Test
    fun `the debug log says it pinged again`() {
        val run = Run(debug = true)
        run.post()
        run.due()
        runBlocking { run.processor.flush() }
        assertEquals(1, run.rig.log().count { it.reason == "picked-direct. Pinged again after 10 min" })
    }

    @Test
    fun `the timer and the alarm together play it once`() {
        val run = Run(main = CoroutineScope(Dispatchers.Main.immediate))
        run.post()
        now += 10 * MINUTE
        // The timer wakes, and the alarm asks while it is still reading.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31))
        val asked = CoroutineScope(Dispatchers.Main.immediate).launch { run.processor.again.due() }
        repeat(300) {
            shadowOf(Looper.getMainLooper()).idle()
            if (asked.isCompleted && run.rig.pinged.size > 1) return@repeat
            Thread.sleep(2)
        }
        assertTrue(asked.isCompleted)
        assertEquals(listOf("Rahul", "Rahul"), run.rig.pinged)
    }

    @Test
    fun `the timer plays it without the alarm`() {
        val run = Run(main = CoroutineScope(Dispatchers.Main.immediate))
        run.post()
        now += 10 * MINUTE
        for (i in 1..300) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31))
            if (run.rig.pinged.size > 1) break
            Thread.sleep(10)
        }
        assertEquals(listOf("Rahul", "Rahul"), run.rig.pinged)
    }

    @Test
    @Config(application = TestGuardApp::class)
    fun `the alarm is set for the time given, on the minute where allowed, and cancelled when nothing waits`() {
        val context = RuntimeEnvironment.getApplication()
        val manager = shadowOf(context.getSystemService(AlarmManager::class.java))
        for (allowed in listOf(true, false)) {
            ShadowAlarmManager.setCanScheduleExactAlarms(allowed)
            assertEquals(allowed, PingAgain.onTime(context))
            PingAgain.setFor(context, NOON)
            assertEquals(NOON, manager.scheduledAlarms.single().triggerAtTime)
            PingAgain.setFor(context, NOON + MINUTE)
            val alarm = manager.scheduledAlarms.single()
            assertEquals(NOON + MINUTE, alarm.triggerAtTime)
            assertTrue(alarm.isAllowWhileIdle)
            // No window to be late in means exact.
            assertEquals(allowed, alarm.windowLengthMs == 0L)
            PingAgain.setFor(context, null)
            assertTrue(manager.scheduledAlarms.isEmpty())
        }
    }

    @Test
    fun `asked before its time, as when the permission comes, it only sets the alarm again`() {
        val run = Run()
        run.post()
        run.due(MINUTE)
        assertEquals(1, run.rig.pinged.size)
        assertEquals(listOf<Long?>(NOON + 10 * MINUTE, NOON + 10 * MINUTE), alarms)
    }
}
