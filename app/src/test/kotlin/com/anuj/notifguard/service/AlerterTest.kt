package com.anuj.notifguard.service

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.core.PingSound
import com.anuj.notifguard.core.PingVibration
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AlerterTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val heard = mutableListOf<Any>()
    private var now = 10_000L
    private val alerter = Alerter(
        context,
        object : AlertOutput {
            override fun sound(sound: PingSound) {
                heard += sound
            }

            override fun vibrate(vibration: PingVibration) {
                heard += vibration
            }
        },
        { now },
    )
    private val rahul = RAHUL.copy(id = 1, sound = PingSound.BELL, vibration = PingVibration.TICK)

    @Test
    fun `normal mode plays sound and vibration`() {
        alerter.ping(rahul)
        assertEquals(listOf<Any>(PingSound.BELL, PingVibration.TICK), heard)
    }

    @Test
    fun `vibrate mode only vibrates and silent does nothing`() {
        audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        alerter.ping(rahul)
        assertEquals(listOf<Any>(PingVibration.TICK), heard)
        audio.ringerMode = AudioManager.RINGER_MODE_SILENT
        now += 5000
        alerter.ping(rahul)
        alerter.pingDefault()
        assertEquals(1, heard.size)
    }

    @Test
    fun `do not disturb does nothing`() {
        shadowOf(notifications).setNotificationPolicyAccessGranted(true)
        notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        alerter.ping(rahul)
        alerter.pingDefault()
        assertTrue(heard.isEmpty())
    }

    @Test
    fun `the private person never makes a sound`() {
        alerter.ping(PRIYA.copy(id = 2, sound = PingSound.BELL, vibration = PingVibration.HEARTBEAT))
        assertEquals(listOf<Any>(PingVibration.HEARTBEAT), heard)
    }

    @Test
    fun `bursts from one contact are limited but others get through`() {
        alerter.ping(rahul)
        now += 1000
        alerter.ping(rahul)
        assertEquals(2, heard.size)
        alerter.pingDefault()
        assertEquals(4, heard.size)
        now += 600
        alerter.ping(rahul)
        assertEquals(6, heard.size)
    }

    @Test
    fun `synthesised tones are short, audible and end silent`() {
        for (sound in listOf(PingSound.SOFT, PingSound.BELL)) {
            val pcm = Tones.render(sound)
            assertTrue(pcm.size < Tones.RATE)
            val peak = pcm.maxOf { abs(it.toInt()) }
            assertTrue("peak $peak", peak in 4000..30_000)
            assertEquals(0, pcm.first().toInt())
            assertEquals(0, pcm.last().toInt())
        }
    }
}
