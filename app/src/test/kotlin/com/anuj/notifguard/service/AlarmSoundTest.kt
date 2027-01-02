package com.anuj.notifguard.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.Fake
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.core.PingSound
import com.anuj.notifguard.core.PingVibration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AlarmSoundTest {
    private val context: android.content.Context = ApplicationProvider.getApplicationContext()
    private val heard = mutableListOf<String>()
    private var now = 10_000L
    private val sound = Uri.parse("content://clock/alarm")

    private val alarms = AlarmSound(
        context,
        object : AlarmOutput {
            override fun play(uri: Uri, looping: Boolean, millis: Long) {
                heard += if (looping) "loop $millis" else "once $millis"
            }

            override fun stop() {
                heard += "stop"
            }
        },
        { now },
    ).apply { muted = true }

    private fun channel(usage: Int = AudioAttributes.USAGE_ALARM, uri: Uri? = sound) =
        NotificationChannel("c", "c", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(uri, AudioAttributes.Builder().setUsage(usage).build())
        }

    private fun card(flags: Int = 0): StatusBarNotification =
        Fake.plain("com.sec.android.app.clockpackage", "Alarm", "7:00").also { it.notification.flags = flags }

    private fun post(
        sbn: StatusBarNotification = card(),
        channel: NotificationChannel = channel(),
        importance: Int = 4,
        passesDnd: Boolean = true,
        private: Boolean = false,
    ) = alarms.posted(sbn, channel, importance, passesDnd, private)

    @Test fun `an alarm channel's sound is played once`() {
        post()
        post()
        assertEquals(listOf("once 30000"), heard)
    }

    @Test fun `an insistent one loops, is not started over, and stops when removed`() {
        val ringing = card(Notification.FLAG_INSISTENT)
        post(ringing)
        now += 60_000
        post(ringing)
        alarms.gone(ringing.key)
        assertEquals(listOf("loop 180000", "stop"), heard)
    }

    @Test fun `nothing else is played`() {
        post(channel = channel(AudioAttributes.USAGE_NOTIFICATION))
        post(channel = channel(uri = null))
        post(importance = 2)
        post(passesDnd = false)
        post(private = true)
        alarms.muted = false
        post()
        assertEquals(emptyList<String>(), heard)
    }

    @Test fun `what was there before a restart is not replayed`() {
        val ringing = card(Notification.FLAG_INSISTENT)
        alarms.old(ringing.key)
        post(ringing)
        assertEquals(emptyList<String>(), heard)
    }

    @Test fun `only alert once is honoured`() {
        val once = card(Notification.FLAG_ONLY_ALERT_ONCE)
        post(once)
        now += 60_000
        post(once)
        assertEquals(1, heard.size)
    }

    @Test fun `a call stops a new one being played`() {
        context.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_IN_CALL
        post()
        assertEquals(emptyList<String>(), heard)
    }

    @Test fun `what may be a private person's is said to be`() {
        val rig = Rig(PRIYA, RAHUL)
        fun private(sbn: StatusBarNotification) = rig.processor.mayBePrivate(RawExtractor.extract(sbn))
        assertEquals(true, private(Fake.dm("Priya", "hi")))
        assertEquals(true, private(Fake.plain("com.calendar", "Call Priya Sharma", "6 pm")))
        assertEquals(false, private(Fake.plain("com.calendar", "Call Rahul", "6 pm")))
        assertEquals(false, private(card()))
    }

    @Test fun `the default ping is got ready off the main thread and again when it changes`() {
        val made = mutableListOf<String>()
        var uri = Uri.parse("content://a")
        val output = DeviceAlertOutput(context, DeviceAlarmOutput(context), { uri }) { opened, _ ->
            made += "open $opened"
            object : Tone {
                override fun play() {
                    made += "play $opened"
                }

                override fun stop() = Unit
            }
        }
        val thread = shadowOf(output.playing)
        thread.idle()
        assertEquals(listOf("open content://a"), made)
        output.sound(PingSound.DEFAULT)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        thread.idle()
        uri = Uri.parse("content://b")
        output.sound(PingSound.DEFAULT)
        thread.idle()
        output.vibrate(PingVibration.NONE)
        assertEquals(listOf("open content://a", "play content://a", "open content://b", "play content://b"), made)
    }
}
