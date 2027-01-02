package com.anuj.notifguard.service

import android.os.Looper
import com.anuj.notifguard.Fake
import com.anuj.notifguard.FakeCrypto
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RealAppGraph
import com.anuj.notifguard.WatchedCrypto
import android.service.notification.NotificationListenerService
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.data.Box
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

class TestGuardApp : GuardApp() {
    override fun createGraph() = RealAppGraph(this, FakeCrypto(), com.anuj.notifguard.FakeUpdates())
}

private fun settle(tries: Int = 300, done: () -> Boolean) {
    repeat(tries) {
        shadowOf(Looper.getMainLooper()).idle()
        if (done()) return
        Thread.sleep(10)
    }
    error("Timed out")
}

class WithheldGuardApp : GuardApp() {
    val crypto = WatchedCrypto().apply { withheld = true }
    override fun createGraph() = RealAppGraph(this, crypto, com.anuj.notifguard.FakeUpdates())
}

@RunWith(RobolectricTestRunner::class)
@Config(application = WithheldGuardApp::class)
class LockedServiceTest {
    @Test
    fun `the phone is not muted while locked, and the shade is swept by itself when the key comes`() {
        val app = RuntimeEnvironment.getApplication() as WithheldGuardApp
        val repository = app.graph.repository
        runBlocking {
            repository.awaitReady()
            repository.updateSettings { it.copy(othersMode = OthersMode.TUCK_AWAY) }
        }
        val service = Robolectric.buildService(GuardListenerService::class.java).create().get()
        val shadow = shadowOf(service)
        shadow.addActiveNotification(Fake.dm("Neha", "hello"))

        service.onListenerConnected()
        repeat(30) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
        assertEquals(0, service.currentListenerHints)
        assertEquals(1, service.activeNotifications.size)

        // Nobody is saved, so the list of contacts is the same before and after.
        app.crypto.withheld = false
        settle(1_500) {
            service.activeNotifications.isEmpty() &&
                service.currentListenerHints == NotificationListenerService.HINT_HOST_DISABLE_NOTIFICATION_EFFECTS
        }
        service.onDestroy()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestGuardApp::class)
class ServiceTest {

    @Test
    fun `the service hides her, on post and when she was already showing on connect`() {
        val graph = (RuntimeEnvironment.getApplication() as GuardApp).graph
        runBlocking {
            graph.repository.awaitReady()
            graph.repository.saveContact(PRIYA)
        }
        val service = Robolectric.buildService(GuardListenerService::class.java).create().get()
        val shadow = shadowOf(service)
        shadow.addActiveNotification(Fake.dm("Priya", "waiting"))

        service.onListenerConnected()
        settle { service.activeNotifications.isEmpty() }

        val posted = Fake.dm("Priya", "new one", time = 5001)
        shadow.addActiveNotification(posted)
        service.onNotificationPosted(posted)
        settle { service.activeNotifications.isEmpty() }

        runBlocking { graph.processor.flush() }
        val vault = runBlocking { graph.repository.messages(Box.VAULT).first() }
        assertEquals(2, vault.size)
        assertTrue(GuardListenerService.connected)
        val later = Fake.dm("Neha", "still here", time = 5002)
        shadow.addActiveNotification(later)
        service.onNotificationPosted(later)
        runBlocking { graph.repository.saveContact(PRIYA.copy(name = "Neha", handles = emptyList())) }
        settle { service.activeNotifications.isEmpty() }
        service.onDestroy()
    }
}
