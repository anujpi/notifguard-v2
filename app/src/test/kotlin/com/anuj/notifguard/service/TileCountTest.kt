package com.anuj.notifguard.service

import android.app.NotificationManager
import android.content.ComponentName
import android.os.Looper
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.StoredMessage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(application = TestGuardApp::class, sdk = [33])
class TileCountTest {
    private val app = RuntimeEnvironment.getApplication() as GuardApp

    private fun settle() = repeat(60) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250)) }

    private fun await(tile: GuardTileService, subtitle: String?) {
        for (i in 1..200) {
            shadowOf(Looper.getMainLooper()).idle()
            if (tile.qsTile.subtitle?.toString() == subtitle) break
            Thread.sleep(10)
        }
        assertEquals(subtitle, tile.qsTile.subtitle?.toString())
    }

    private fun held(id: Long) = StoredMessage(0, Box.QUIET, null, "com.whatsapp", null, "Vivek", "chai $id", id, false, "q-$id")

    @Test fun `the tile counts what is new in the Quiet box, unless the guard is off or stopped`() {
        shadowOf(app.getSystemService(NotificationManager::class.java))
            .setNotificationListenerAccessGranted(ComponentName(app, GuardListenerService::class.java), true)
        val repository = app.graph.repository
        runBlocking { repository.awaitReady() }
        val tile = Robolectric.buildService(GuardTileService::class.java).create().get()
        app.watchdog.connected()
        tile.onStartListening()
        app.watchdog.connected()
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(tile.qsTile.subtitle)
        runBlocking { repository.addMessages(List(7) { held(it + 1L) }) }
        await(tile, "7 new in Quiet box")
        runBlocking { repository.markRead(Box.QUIET) }
        await(tile, null)
        runBlocking { repository.addMessages(listOf(held(9))) }
        await(tile, "1 new in Quiet box")
        runBlocking { repository.updateSettings { it.guard(false) } }
        await(tile, null)
        runBlocking { repository.updateSettings { it.guard(true) } }
        settle()
        await(tile, "Stopped")
    }
}
