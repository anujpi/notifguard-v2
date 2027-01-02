package com.anuj.notifguard.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.anuj.notifguard.Fake
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.data.Box
import java.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private val MUTED = NotificationListenerService.HINT_HOST_DISABLE_NOTIFICATION_EFFECTS

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = TestGuardApp::class)
class ProofLineTest {
    private val app = RuntimeEnvironment.getApplication() as GuardApp

    private fun idle(millis: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private fun sbn(packageName: String, channel: String, id: Int, flags: Int = 0): StatusBarNotification {
        val note = Notification.Builder(app, channel).setContentTitle("t").build().also { it.flags = flags }
        @Suppress("DEPRECATION")
        return StatusBarNotification(packageName, packageName, id, ProofLine.TAG, 0, 0, 0, note, android.os.Process.myUserHandle(), 1)
    }

    private val hints = mutableListOf<Boolean>()
    private var wanted = true
    private val listener = ProofListener({ hints += it }, { wanted }, { 0 })

    @Test fun `a lifted mute comes back by itself after the hard limit`() {
        assertTrue(listener.lift())
        idle(ProofListener.LIMIT_MILLIS - 1)
        assertEquals(listOf(false), hints)
        idle(2)
        assertEquals(listOf(false, true), hints)
        assertFalse(listener.lifted)
    }

    @Test fun `restoring puts back what is wanted now, once`() {
        listener.lift()
        wanted = false
        listener.restore()
        listener.restore()
        idle(ProofListener.LIMIT_MILLIS * 2)
        assertEquals(listOf(false, false), hints)
    }

    @Test fun `a mute that isn't wanted is not touched`() {
        wanted = false
        assertFalse(listener.lift())
        assertEquals(emptyList<Boolean>(), hints)
    }

    @Test fun `only our own test channel answers, and others end the window`() {
        ProofLine.listener = listener
        val heard = ProofLine.expect(7)
        listener.lift()
        ProofLine.posted(sbn("other.app", ProofLine.CHANNEL, 7, Notification.FLAG_ONGOING_EVENT), app.packageName)
        ProofLine.posted(sbn(app.packageName, "stopped", 7), app.packageName)
        assertFalse(heard.isCompleted)
        assertTrue("an ongoing one makes no sound", listener.lifted)
        ProofLine.posted(sbn(app.packageName, ProofLine.CHANNEL, 7), app.packageName)
        assertTrue(heard.isCompleted)
        ProofLine.posted(sbn("other.app", "x", 1), app.packageName)
        assertFalse(listener.lifted)
        assertTrue(listener.disturbed)
        ProofLine.listener = null
    }

    @Test fun `the service gives the mute back for another's notification, on stopping, and to the next process`() {
        runBlocking { app.graph.repository.awaitReady() }
        val service = Robolectric.buildService(GuardListenerService::class.java).create().get()
        service.onListenerConnected()
        idle()
        assertEquals(MUTED, service.currentListenerHints)

        assertTrue(ProofLine.listener!!.lift())
        assertEquals(0, service.currentListenerHints)
        service.onNotificationPosted(Fake.dm("Neha", "hello"))
        assertEquals(MUTED, service.currentListenerHints)

        ProofLine.listener!!.lift()
        service.onDestroy()
        assertEquals(MUTED, service.currentListenerHints)
        assertEquals(null, ProofLine.listener)

        // A process that died while lifted leaves no hint behind; the next listener sets it without being asked.
        val next = Robolectric.buildService(GuardListenerService::class.java).create().get()
        next.onListenerConnected()
        idle()
        assertEquals(MUTED, next.currentListenerHints)
        next.onDestroy()
    }

    @Test fun `the test notification is posted on its own channel and the sample is kept nowhere`() {
        val graph = (app as GuardApp).graph
        runBlocking { graph.repository.awaitReady() }
        val manager = app.getSystemService(NotificationManager::class.java)
        val bench = AndroidProofBench(app, graph)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, bench.state().importance)
        bench.post()
        assertEquals(ProofLine.CHANNEL, shadowOf(manager).allNotifications.single().channelId)
        bench.clear()
        assertEquals(0, shadowOf(manager).allNotifications.size)

        bench.announce(true)
        idle()
        runBlocking {
            graph.processor.flush()
            Box.entries.forEach { assertEquals(emptyList<Any>(), graph.repository.messages(it).first()) }
            assertEquals(emptyList<Any>(), graph.repository.seenSenders().first())
            assertEquals(emptyList<Any>(), graph.repository.debugLog().first())
        }

        manager.createNotificationChannel(NotificationChannel(ProofLine.CHANNEL, "Proof test", NotificationManager.IMPORTANCE_NONE))
    }
}
