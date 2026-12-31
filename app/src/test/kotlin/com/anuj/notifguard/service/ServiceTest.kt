package com.anuj.notifguard.service

import android.os.Looper
import com.anuj.notifguard.Fake
import com.anuj.notifguard.FakeCrypto
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RealAppGraph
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
    override fun createGraph() = RealAppGraph(this, FakeCrypto())
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestGuardApp::class)
class ServiceTest {

    private fun settle(done: () -> Boolean) {
        repeat(300) {
            shadowOf(Looper.getMainLooper()).idle()
            if (done()) return
            Thread.sleep(10)
        }
        error("Timed out")
    }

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
