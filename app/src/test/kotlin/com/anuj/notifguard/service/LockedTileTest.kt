package com.anuj.notifguard.service

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.ComponentName
import android.os.Looper
import android.service.quicksettings.TileService
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.core.modeAt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowTileService
import java.time.Duration

/** The shadow's unlockAndRun unlocks before it runs, so a phone still locked afterwards was never asked for its code. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestGuardApp::class, sdk = [33])
class LockedTileTest {
    private val app = RuntimeEnvironment.getApplication() as GuardApp
    private val repository get() = app.graph.repository

    private fun pass() = repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250)) }

    private inline fun <reified T : TileService> locked(secure: Boolean = true): T {
        runBlocking {
            repository.awaitReady()
            // Waits for the first start's clearing up, which holds back other writes.
            repository.updateSettings { it }
        }
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(secure)
        val service = Robolectric.buildService(T::class.java).create().get()
        Shadow.extract<ShadowTileService>(service).setLocked(true)
        return service
    }

    private fun listening() {
        shadowOf(app.getSystemService(NotificationManager::class.java))
            .setNotificationListenerAccessGranted(ComponentName(app, GuardListenerService::class.java), true)
        app.watchdog.connected()
    }

    @Test
    fun `switching the guard off asks for the code, switching it on does not`() {
        listening()
        val off = locked<GuardTileService>()
        off.onClick()
        pass()
        assertFalse(off.isLocked)
        assertFalse(repository.settings.value.guardOn)

        val on = locked<GuardTileService>()
        on.onClick()
        pass()
        assertTrue(on.isLocked)
        assertTrue(repository.settings.value.guardOn)
    }

    @Test
    fun `a mode is started only after the code`() {
        val tile = locked<ModeTileService>()
        tile.onClick()
        pass()
        assertFalse(tile.isLocked)
        assertNotNull(repository.settings.value.modeAt(System.currentTimeMillis()))
    }

    @Test
    fun `with no code set there is nothing to ask for`() {
        val tile = locked<ModeTileService>(secure = false)
        tile.onClick()
        pass()
        assertEquals(true, tile.isLocked)
        assertNotNull(repository.settings.value.modeAt(System.currentTimeMillis()))
    }
}
