package com.anuj.notifguard.service

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import android.service.quicksettings.Tile
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.MainActivity
import com.anuj.notifguard.TURN_AGAIN
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
class WatchdogPhoneTest {
    private val app = RuntimeEnvironment.getApplication() as GuardApp
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val listener = ComponentName(app, GuardListenerService::class.java)

    private fun setUp(granted: Boolean) {
        shadowOf(manager).setNotificationListenerAccessGranted(listener, granted)
        runBlocking {
            app.graph.repository.awaitReady()
            app.graph.repository.updateSettings { it.copy(setupDone = true) }
        }
        // The look taken as the process started is over before the test begins.
        pass()
    }

    /** Lets the watchdog's waits pass. */
    private fun pass() = repeat(60) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250)) }

    private fun warnings() = shadowOf(manager).allNotifications.map { it.extras.getString("android.title") }

    private fun alarms() = shadowOf(app.getSystemService(AlarmManager::class.java)).scheduledAlarms
        .filter { shadowOf(it.operation).savedIntent.component?.className == WatchdogReceiver::class.java.name }

    @Test
    fun `the alarm's receiver heals, warns once and arms the next`() {
        setUp(granted = true)
        WatchdogReceiver().onReceive(app, Intent())
        pass()
        WatchdogReceiver().onReceive(app, Intent())
        pass()
        assertEquals(listOf("NotifGuard has stopped"), warnings())
        assertEquals("inexact, and only one", listOf(AlarmManager.ELAPSED_REALTIME_WAKEUP), alarms().map { it.type })
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, app.packageManager.getComponentEnabledSetting(listener))
        app.watchdog.connected()
        assertTrue(warnings().isEmpty())
    }

    @Test
    fun `the notice says what Home says to do`() {
        setUp(granted = true)
        app.watchdog.check()
        pass()
        val text = shadowOf(manager).allNotifications.single().extras.getString("android.text")
        assertEquals("Everyone's notifications ring again. $TURN_AGAIN", text)
    }

    @Test
    fun `it says when access was taken away`() {
        setUp(granted = false)
        app.watchdog.check()
        pass()
        assertEquals(listOf("NotifGuard lost notification access"), warnings())
    }

    @Test
    fun `an update arms the alarms again`() = armsAgainAfter(Intent.ACTION_MY_PACKAGE_REPLACED)

    @Test
    fun `so does a restart of the phone, which the app is told of`() {
        armsAgainAfter(Intent.ACTION_BOOT_COMPLETED)
        val told = app.packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_BOOT_COMPLETED).setPackage(app.packageName), 0)
        assertEquals(listOf(WatchdogReceiver::class.java.name), told.map { it.activityInfo.name })
    }

    private fun armsAgainAfter(what: String) {
        setUp(granted = true)
        val later = System.currentTimeMillis() + 3_600_000
        runBlocking { app.graph.repository.updateSettings { it.guard(false, later) } }
        WatchdogReceiver().onReceive(app, Intent(what))
        val all = shadowOf(app.getSystemService(AlarmManager::class.java))
        for (i in 1..200) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            if (all.scheduledAlarms.size == 2) break
            Thread.sleep(10)
        }
        assertEquals(1, alarms().size)
        assertTrue(all.scheduledAlarms.any { it.triggerAtMs == later })
    }

    private fun tile(): GuardTileService {
        val service = Robolectric.buildService(GuardTileService::class.java).create().get()
        service.onStartListening()
        shadowOf(Looper.getMainLooper()).idle()
        return service
    }

    @Test
    fun `the tile says Stopped only once the check has given up, and a tap then opens the app`() {
        setUp(granted = true)
        val service = tile()
        assertNull("not while it may still be binding", service.qsTile.subtitle)
        assertEquals(Tile.STATE_ACTIVE, service.qsTile.state)
        pass()
        assertEquals("Stopped", service.qsTile.subtitle)
        assertEquals(Tile.STATE_INACTIVE, service.qsTile.state)
        service.onClick()
        assertEquals(MainActivity::class.java.name, shadowOf(app).nextStartedActivity.component?.className)
        assertTrue("and stays on", app.graph.repository.settings.value.guardOn)
    }

    @Test
    fun `the tile says Stopped at once without access`() {
        setUp(granted = false)
        assertEquals("Stopped", tile().qsTile.subtitle)
    }

    @Test
    fun `the tile of a guard that is off just says off, and switches it on`() {
        setUp(granted = false)
        runBlocking { app.graph.repository.updateSettings { it.guard(false) } }
        val service = tile()
        assertNull(service.qsTile.subtitle)
        assertEquals(Tile.STATE_INACTIVE, service.qsTile.state)
        service.onClick()
        pass()
        assertTrue(app.graph.repository.settings.value.guardOn)
    }
}
