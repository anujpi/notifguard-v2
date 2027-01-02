package com.anuj.notifguard.service

import android.os.Looper
import com.anuj.notifguard.Fake
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.core.RawNotification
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

class SnapshotTest {
    private fun raw(key: String) = RawNotification(key = key, packageName = "p")

    @Test
    fun `the shade is read once until something new arrives, and removals are taken out`() {
        val live = FakeShade()
        live.shown["a"] = raw("a")
        live.shown["b"] = raw("b")
        val snapshot = Snapshot(live)
        assertEquals(2, snapshot.active().size)
        snapshot.cancel("a")
        assertEquals(listOf("b"), snapshot.active().map { it.key })
        assertEquals(1, live.reads)
        live.shown["c"] = raw("c")
        snapshot.stale()
        assertEquals(listOf("b", "c"), snapshot.active().map { it.key })
        assertEquals(2, live.reads)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestGuardApp::class)
class SweepTest {
    @Test
    fun `a full shade is gone over a piece at a time, and all of it`() {
        val graph = (RuntimeEnvironment.getApplication() as GuardApp).graph
        runBlocking {
            graph.repository.awaitReady()
            graph.repository.saveContact(PRIYA)
        }
        val service = Robolectric.buildService(GuardListenerService::class.java).create().get()
        val shadow = shadowOf(service)
        repeat(20) { shadow.addActiveNotification(Fake.dm("Priya", "line $it", time = 5000L + it)) }
        repeat(5) { shadow.addActiveNotification(Fake.plain("com.example.files$it", "Copying", "half way")) }
        service.onListenerConnected()
        for (i in 1..300) {
            shadowOf(Looper.getMainLooper()).idle()
            if (service.activeNotifications.size == 5) break
            Thread.sleep(10)
        }
        assertTrue(service.activeNotifications.none { it.packageName == "com.whatsapp" })
        service.onDestroy()
    }
}
