package com.anuj.notifguard.service

import android.app.NotificationManager
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.Fake
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.PingPlayer
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.PingSound
import com.anuj.notifguard.core.PingVibration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class RingTwiceTest {
    private val context: android.content.Context = ApplicationProvider.getApplicationContext()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val rang = mutableListOf<String>()
    private var now = 10_000L

    private val alerter = Alerter(
        context,
        object : AlertOutput {
            override fun sound(sound: PingSound) = Unit
            override fun vibrate(vibration: PingVibration) = Unit
            override fun ring() {
                rang += "ring"
            }

            override fun hush() {
                rang += "hush"
            }
        },
        { now },
    )

    private fun silent() {
        shadowOf(notifications).setNotificationPolicyAccessGranted(true)
        audio.ringerMode = AudioManager.RINGER_MODE_SILENT
    }

    private fun callTwice(contact: Contact, guardOn: Boolean = true, then: (Rig, GuardProcessor) -> Unit = { _, _ -> }) {
        silent()
        val rig = Rig(contact, settings = { it.copy(guardOn = guardOn) })
        val processor = rig.newProcessor(clock = { now }, pings = alerter as PingPlayer)
        val call = Fake.ringing("Rahul".takeIf { contact.name == "Rahul" } ?: "Priya")
        rig.post(call, through = processor)
        now += 30_000
        rig.shade.shown.clear()
        processor.gone(call.key)
        now += 30_000
        rig.post(call, through = processor)
        rig.post(call, through = processor)
        processor.gone(call.key)
        then(rig, processor)
    }

    private val rahul = RAHUL.copy(ringTwice = true)

    @Test fun `the second call rings, and taking it down stops it`() {
        callTwice(rahul)
        assertEquals(listOf("ring", "hush"), rang)
    }

    @Test fun `a caller who gives up doesn't stop it, turning the call down does`() {
        callTwice(rahul) { rig, processor ->
            now += 1_000
            rig.post(Fake.missedCall("Rahul"), through = processor)
        }
        assertEquals(listOf("ring", "hush", "ring"), rang)
    }

    @Test fun `not unless asked for`() {
        callTwice(RAHUL)
        assertEquals(emptyList<String>(), rang)
    }

    @Test fun `never for a private person, whatever the field says`() {
        callTwice(PRIYA.copy(ringTwice = true))
        assertEquals(emptyList<String>(), rang)
    }

    @Test fun `not with the guard off or the person switched off`() {
        callTwice(rahul, guardOn = false)
        callTwice(rahul.copy(enabled = false))
        assertEquals(emptyList<String>(), rang)
    }

    @Test fun `total silence is kept, and a ringer that is on needs no help`() {
        silent()
        notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
        alerter.ringThrough("a")
        notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        alerter.ringThrough("a")
        audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        audio.mode = AudioManager.MODE_IN_CALL
        alerter.ringThrough("a")
        assertEquals(emptyList<String>(), rang)
        audio.mode = AudioManager.MODE_NORMAL
        alerter.ringThrough("a")
        alerter.hush("another")
        alerter.hush("a")
        assertEquals(listOf("ring", "hush"), rang)
    }
}
