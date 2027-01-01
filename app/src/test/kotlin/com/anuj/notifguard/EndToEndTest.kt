package com.anuj.notifguard

import android.app.KeyguardManager
import android.content.Intent
import android.os.Looper
import android.view.WindowManager
import android.service.notification.StatusBarNotification
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.service.GuardListenerService
import com.anuj.notifguard.service.TestGuardApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowSettings
import java.time.Duration

/** The shipped wiring, nothing faked but the encryption key: a notification goes in, windows come out. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestGuardApp::class)
class EndToEndTest {
    private val app = RuntimeEnvironment.getApplication() as GuardApp
    private lateinit var service: GuardListenerService

    private fun until(what: String, done: () -> Boolean) {
        repeat(400) {
            shadowOf(Looper.getMainLooper()).idle()
            if (done()) return
            Thread.sleep(10)
        }
        error("Timed out: $what")
    }

    private fun overlays(): List<WindowManager.LayoutParams> {
        val type = Class.forName("android.view.WindowManagerGlobal")
        val global = type.getMethod("getInstance").invoke(null)
        val all = type.getDeclaredField("mParams").apply { isAccessible = true }.get(global) as List<*>
        return all.filterIsInstance<WindowManager.LayoutParams>()
            .filter { it.type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY }
    }

    private fun post(sbn: StatusBarNotification) {
        shadowOf(service).addActiveNotification(sbn)
        service.onNotificationPosted(sbn)
    }

    private fun stored(box: Box) = runBlocking {
        app.graph.processor.flush()
        app.graph.repository.messages(box).first().map { it.text }
    }

    @Before
    fun setUp() {
        // Endless animations would otherwise keep the main looper busy forever.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        ShadowSettings.setCanDrawOverlays(true)
        runBlocking {
            app.graph.repository.awaitReady()
            listOf(PRIYA, RAHUL, COLLEGE).forEach { app.graph.repository.saveContact(it) }
        }
        service = Robolectric.buildService(GuardListenerService::class.java).create().get()
        service.onListenerConnected()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        app.graph.banners.dismissAll()
        service.onDestroy()
    }

    @Test
    fun `her message leaves the shade, plays her secure animation and lands in the vault`() {
        post(Fake.dm("Priya", "miss you"))
        until("hidden") { service.activeNotifications.isEmpty() }
        until("animation") { overlays().size == 2 }
        assertTrue(overlays().all { it.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 })
        assertEquals(listOf("miss you"), stored(Box.VAULT))
        assertTrue(stored(Box.INBOX).isEmpty() && stored(Box.QUIET).isEmpty())
    }

    private fun notes() = shadowOf(app.getSystemService(android.app.NotificationManager::class.java)).allNotifications

    @Test
    fun `her messages leave a letter and a count in the shade until they are read`() {
        post(Fake.dm("Priya", "miss you"))
        until("one") { notes().size == 1 }
        post(Fake.whatsApp("Priya", Fake.Line("Priya", "miss you", 5000), Fake.Line("Priya", "call me", 6000)))
        until("two") { notes().singleOrNull()?.number == 2 }
        val note = notes().single()
        assertEquals("P", note.extras.getString("android.title"))
        assertEquals("2 messages", note.extras.getString("android.text"))
        assertEquals("not on the lock screen", android.app.Notification.VISIBILITY_SECRET, note.visibility)
        val everything = note.extras.keySet().joinToString { k -> "${note.extras.get(k)}" } + note.tickerText
        assertTrue(everything, listOf("Priya", "miss you", "call me", "WhatsApp").none { it in everything })
        // Swiped away, it stays away until there is more.
        val manager = app.getSystemService(android.app.NotificationManager::class.java)
        manager.cancelAll()
        runBlocking { app.graph.repository.saveContact(app.graph.repository.contacts.value.first { it.name == PRIYA.name }.copy(symbol = "x")) }
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
        assertTrue(notes().isEmpty())
        post(Fake.dm("Priya", "hello?", time = 7000))
        until("three") { notes().singleOrNull()?.number == 3 }
        runBlocking { app.graph.repository.markRead(Box.VAULT) }
        until("gone") { notes().isEmpty() }
    }

    @Test
    fun `no count in the shade when that is off, and nobody else gets one`() {
        runBlocking { app.graph.repository.updateSettings { it.copy(privateInShade = false) } }
        post(Fake.dm("Priya", "miss you"))
        post(Fake.dm("Rahul", "library?"))
        assertEquals(listOf("miss you"), stored(Box.VAULT))
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
        assertTrue(notes().isEmpty())
    }

    @Test
    fun `a picked person keeps their notification and gets a banner`() {
        post(Fake.dm("Rahul", "library?"))
        until("banner") { overlays().size == 1 }
        assertEquals(1, service.activeNotifications.size)
        assertEquals(listOf("library?"), stored(Box.INBOX))
    }

    @Test
    fun `a stranger stays in the shade without any banner`() {
        post(Fake.dm("Somebody", "hello"))
        assertEquals(listOf("hello"), stored(Box.QUIET))
        assertEquals(1, service.activeNotifications.size)
        assertTrue(overlays().isEmpty())
    }

    @Test
    fun `nothing is drawn while locked, and her animation plays after unlocking`() {
        val keyguard = shadowOf(app.getSystemService(KeyguardManager::class.java))
        keyguard.setKeyguardLocked(true)
        post(Fake.dm("Priya", "good night"))
        until("hidden") { service.activeNotifications.isEmpty() }
        assertTrue(overlays().isEmpty())
        // The lock screen says that something came, and nothing that could say from whom.
        fun seen() = notes().filter { it.visibility == android.app.Notification.VISIBILITY_PUBLIC }
        val note = seen().single()
        assertEquals("Private message", note.extras.getString("android.title"))
        val everything = note.extras.keySet().joinToString { k -> "${note.extras.get(k)}" } + note.tickerText
        assertTrue(everything, listOf("Priya", "good night", "WhatsApp").none { it in everything })
        keyguard.setKeyguardLocked(false)
        app.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        until("animation") { overlays().size == 2 }
        assertTrue(seen().isEmpty())
    }
}

/** The real activity on the real graph. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestGuardApp::class)
class LaunchTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun `the app opens on setup the first time`() {
        compose.mainClock.autoAdvance = false
        compose.waitUntil(10_000) {
            compose.mainClock.advanceTimeByFrame()
            runCatching { compose.onNodeWithText("Set it up").assertExists() }.isSuccess
        }
        compose.mainClock.advanceTimeBy(1500)
        compose.onNodeWithText("Set it up").assertIsDisplayed()
    }
}
