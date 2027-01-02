package com.anuj.notifguard.service

import android.app.Notification
import android.os.Looper
import android.service.notification.NotificationListenerService
import com.anuj.notifguard.Fake
import com.anuj.notifguard.Fake.Line
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.WatchedCrypto
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Tier
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Which chats he opens and answers, as the phone tells it. */
@RunWith(RobolectricTestRunner::class)
class HabitPipelineTest {
    private val rig = Rig(RAHUL, PRIYA)

    private fun habits(of: Rig = rig) = runBlocking {
        of.processor.flush()
        of.repository.habits.all().first()
    }

    private fun counts(of: Rig = rig) = habits(of).associate { h -> h.chat.displayName to (h.days.sumOf { it.opens } to h.days.sumOf { it.answers }) }

    private fun tap(key: String) = rig.processor.left(key, opened = true)

    @Test fun `a tap on their notification counts once`() {
        val neha = Fake.dm("Neha", "hello")
        rig.post(neha)
        tap(neha.key)
        tap(neha.key)
        rig.post(neha)
        tap(neha.key)
        assertEquals(mapOf("Neha" to (1 to 0)), counts())
        rig.post(Fake.dm("Neha", "again", time = 9000))
        tap(neha.key)
        assertEquals(mapOf("Neha" to (2 to 0)), counts())
    }

    @Test fun `an answer from the shade counts once, and the tap after it not at all`() {
        val asked = Line("Neha", "coming?", 5000)
        val answered = Fake.whatsApp("Neha", asked, Line(null, "yes", 6000))
        rig.post(Fake.whatsApp("Neha", asked))
        rig.post(answered)
        rig.post(answered)
        tap(answered.key)
        assertEquals(mapOf("Neha" to (0 to 1)), counts())
    }

    @Test fun `an answer in a group counts for the group`() {
        rig.post(Fake.whatsAppGroupLines("Hostel", Line("Vivek", "chai?", 5000), Line(null, "yes", 6000)))
        assertTrue(habits().single().chat.isGroup)
        assertEquals(mapOf("Hostel" to (0 to 1)), counts())
    }

    @Test fun `what was in the shade already counts no answer`() {
        rig.post(Fake.whatsApp("Neha", Line("Neha", "coming?", 5000), Line(null, "yes", 6000)), replay = true)
        assertTrue(habits().isEmpty())
    }

    @Test fun `a swipe, a summary, a call and an app are no signal`() {
        val neha = Fake.dm("Neha", "hello")
        rig.post(neha)
        rig.processor.left(neha.key, opened = false)
        val summary = Fake.whatsAppSummary("Neha: hello", "Aman: hi")
        rig.post(summary)
        tap(summary.key)
        val call = Fake.sbn(
            AppNames.WHATSAPP,
            Notification.Builder(rig.context, "calls").setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Neha").setContentText("Incoming voice call").setCategory(Notification.CATEGORY_CALL).build(),
        )
        rig.post(call)
        tap(call.key)
        val shop = Fake.sbn(
            "in.swiggy.android",
            Notification.Builder(rig.context, "offers").setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Flat 50% off").setContentText("Tonight only").build(),
            id = 9,
        )
        rig.post(shop)
        tap(shop.key)
        assertTrue(habits().isEmpty())
    }

    @Test fun `picked and private chats are never recorded, nor a group message that names the private one`() {
        listOf(
            Fake.dm("Rahul", "hello"),
            Fake.dm("Priya", "hello"),
            Fake.whatsAppGroup("Hostel", "Priya", "hi all"),
            Fake.whatsAppGroup("Flat", "Vivek", "where is Priya"),
        ).forEach {
            rig.post(it)
            tap(it.key)
        }
        rig.post(Fake.whatsApp("Neha", Line("Priya", "psst", 5000), Line(null, "yes", 6000)))
        assertTrue(habits().isEmpty())
    }

    @Test fun `somebody who becomes private after writing is not recorded by the tap`() {
        val neha = Fake.dm("Neha", "hello")
        rig.post(neha)
        runBlocking { rig.repository.saveContact(Contact(name = "Neha", tier = Tier.PRIVATE)) }
        tap(neha.key)
        assertTrue(habits().isEmpty())
    }

    @Test fun `nothing is recorded while contacts can't be read`() {
        val crypto = WatchedCrypto()
        val rig = Rig(crypto = crypto)
        val neha = Fake.dm("Neha", "hello")
        rig.post(neha)
        crypto.withheld = true
        rig.processor.left(neha.key, opened = true)
        runBlocking { rig.processor.flush() }
        crypto.withheld = false
        assertTrue(habits(rig).isEmpty())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestGuardApp::class)
class HabitServiceTest {
    @Test
    fun `the service counts a removal that was his tap, and no other`() {
        val graph = (RuntimeEnvironment.getApplication() as GuardApp).graph
        runBlocking { graph.repository.awaitReady() }
        val service = Robolectric.buildService(GuardListenerService::class.java).create().get()
        val neha = Fake.dm("Neha", "hello")
        val aman = Fake.dm("Aman", "hi")
        listOf(neha, aman).forEach {
            shadowOf(service).addActiveNotification(it)
            service.onNotificationPosted(it)
        }
        service.onNotificationRemoved(neha, null, NotificationListenerService.REASON_CLICK)
        service.onNotificationRemoved(aman, null, NotificationListenerService.REASON_CANCEL)
        shadowOf(Looper.getMainLooper()).idle()
        val names = runBlocking {
            graph.processor.flush()
            graph.repository.habits.all().first().map { it.chat.displayName }
        }
        assertEquals(listOf("Neha"), names)
    }
}
