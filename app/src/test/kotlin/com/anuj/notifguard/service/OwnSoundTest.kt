package com.anuj.notifguard.service

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.Fake
import com.anuj.notifguard.FakeRepository
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.core.PingSound
import com.anuj.notifguard.core.PingVibration
import java.io.ByteArrayInputStream
import java.io.File
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class OwnSoundTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val heard = mutableListOf<Any>()
    private val alerter = Alerter(
        context,
        object : AlertOutput {
            override fun sound(sound: PingSound) {
                heard += sound
            }

            override fun chosen(sound: PingSound, ref: String?, otherwise: PingSound) {
                heard += "$sound $ref else $otherwise"
            }

            override fun vibrate(vibration: PingVibration) {
                heard += vibration
            }
        },
        { 10_000L },
    )
    private val private = PRIYA.copy(id = 2, vibration = PingVibration.TICK).chose(PingSound.CHIME)

    @Test fun `a private person with a sound is heard and felt`() {
        alerter.ping(private)
        assertEquals(listOf<Any>(PingSound.CHIME, PingVibration.TICK), heard)
    }

    @Test fun `theirs follows the ringer, do not disturb and calls`() {
        audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        alerter.preview(private)
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        audio.mode = AudioManager.MODE_IN_CALL
        alerter.preview(private)
        assertEquals(listOf<Any>(PingVibration.TICK, PingVibration.TICK), heard)
        audio.ringerMode = AudioManager.RINGER_MODE_SILENT
        alerter.preview(private)
        shadowOf(notifications).setNotificationPolicyAccessGranted(true)
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        alerter.preview(private)
        assertEquals(2, heard.size)
    }

    @Test fun `a try is not held back and does not hold back a ping`() {
        alerter.preview(private)
        alerter.preview(private)
        alerter.ping(private)
        assertEquals(6, heard.size)
    }

    @Test fun `a chosen sound falls back to the phone's for a picked person and to nothing for a private one`() {
        alerter.ping(RAHUL.copy(id = 1, vibration = PingVibration.NONE).chose(PingSound.PHONE, "content://a"))
        alerter.ping(private.chose(PingSound.FILE, "abc"))
        assertEquals(listOf<Any>("PHONE content://a else DEFAULT", "FILE abc else NONE", PingVibration.TICK), heard)
    }

    @Test fun `their message and their missed call are heard while the phone is locked`() {
        val rig = Rig(PRIYA.chose(PingSound.KNOCK), RAHUL)
        rig.locked = true
        val processor = rig.newProcessor(pings = alerter)
        rig.post(Fake.dm("Priya", "hi"), through = processor)
        assertEquals(listOf<Any>(PingSound.KNOCK, PingVibration.DOUBLE), heard)
    }

    private val made = mutableListOf<String>()
    private var playable = true
    private val output = DeviceAlertOutput(context, DeviceAlarmOutput(context), { Uri.parse("content://phone") }) { uri, _ ->
        tone(uri)
    }.also { it.chosenTone = { uri -> if (playable) tone(uri) else null } }

    private fun tone(uri: Uri) = object : Tone {
        override fun play() {
            made += "play $uri"
        }

        override fun stop() {
            made += "stop $uri"
        }
    }

    private fun idle() = shadowOf(output.playing).idle()

    @Test fun `a chosen sound plays for six seconds at most`() {
        output.chosen(PingSound.PHONE, "content://mine", PingSound.DEFAULT)
        idle()
        assertEquals(listOf("play content://mine"), made)
        shadowOf(output.playing).idleFor(Duration.ofSeconds(6))
        assertEquals(listOf("play content://mine", "stop content://mine"), made)
    }

    @Test fun `the next sound cuts off a chosen one`() {
        output.chosen(PingSound.PHONE, "content://mine", PingSound.DEFAULT)
        output.stopSound()
        idle()
        assertEquals(listOf("play content://mine", "stop content://mine"), made)
    }

    @Test fun `one that can't be played any more gives way`() {
        playable = false
        output.chosen(PingSound.FILE, "gone", PingSound.NONE)
        idle()
        assertEquals(emptyList<String>(), made)
        output.chosen(PingSound.FILE, "gone", PingSound.DEFAULT)
        idle()
        assertEquals("play content://phone", made.last())
    }

    @Test fun `only the phone's own addresses and the copies here are played`() {
        val copy = "123e4567-e89b-12d3-a456-426614174000"
        for ((sound, ref) in listOf(
            PingSound.PHONE to "file:///sdcard/x.mp3", PingSound.PHONE to "http://x.example/a.mp3", PingSound.PHONE to "/sdcard/x.mp3",
            PingSound.FILE to "../shared_prefs/guard_settings.xml", PingSound.FILE to "$copy/..", PingSound.FILE to "gone",
        )) {
            output.chosen(sound, ref, PingSound.NONE)
            idle()
            assertEquals(ref, emptyList<String>(), made)
        }
        output.chosen(PingSound.FILE, copy, PingSound.NONE)
        idle()
        assertTrue(made.single().endsWith("sounds/$copy"))
    }

    /** What Android's own "mute notification effects" takes, whoever plays it. */
    private val muted = setOf(
        AudioAttributes.USAGE_NOTIFICATION, AudioAttributes.USAGE_NOTIFICATION_EVENT,
        AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT, AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_DELAYED,
    )

    @Test fun `no ping is of the kind the guard's own mute takes`() {
        var used: AudioAttributes? = null
        val real = DeviceAlertOutput(context, DeviceAlarmOutput(context), { Uri.parse("content://phone") }) { uri, attributes ->
            used = attributes
            tone(uri)
        }
        shadowOf(real.playing).idle()
        assertFalse(used!!.usage in muted)
        assertEquals(AudioAttributes.USAGE_NOTIFICATION_RINGTONE, pingAudio.usage)
        real.vibrate(PingVibration.DOUBLE)
        val buzz = shadowOf(context.getSystemService(android.os.VibratorManager::class.java).defaultVibrator).vibrationAttributesFromLastVibration
        assertEquals(android.os.VibrationAttributes.USAGE_COMMUNICATION_REQUEST, (buzz as android.os.VibrationAttributes).usage)
    }

    private fun told(alerter: Alerter) = runBlocking { alerter.takeSaid()!!.await() }

    @Test fun `each ping says what came of its sound`() {
        val real = Alerter(context, output, { now })
        val rahul = RAHUL.copy(id = 1)
        real.ping(rahul)
        idle()
        assertTrue(told(real).startsWith("Sound: played, ring volume "))
        assertNull(real.takeSaid())
        real.ping(rahul)
        assertEquals("Sound: none, the last one was just before", told(real))
        now += 5_000
        real.ping(rahul.copy(sound = PingSound.NONE))
        assertEquals("Sound: none, none is chosen for them", told(real))
        now += 5_000
        playable = false
        real.ping(rahul.chose(PingSound.FILE, "gone"))
        idle()
        assertTrue(told(real).startsWith("Sound: the chosen one can't be played, instead: played"))
        audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        now += 5_000
        real.ping(rahul)
        assertEquals("Sound: none, the phone is on vibrate", told(real))
        audio.ringerMode = AudioManager.RINGER_MODE_SILENT
        real.ping(rahul)
        assertEquals("Sound: none, the phone is on silent", told(real))
        assertEquals("the phone is on silent", real.quiet)
    }

    @Test fun `the debug log says it, and the export which sound is theirs`() {
        audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        val rig = Rig(RAHUL.chose(PingSound.CHIME)) { it.copy(debugLogging = true) }
        val processor = rig.newProcessor(pings = Alerter(context, output, { now }))
        rig.post(Fake.dm("Rahul", "hi"), through = processor)
        runBlocking { processor.flush() }
        val entry = rig.log().single()
        assertTrue(entry.reason, ". Sound: none, the phone is on vibrate" in entry.reason)
        val out = com.anuj.notifguard.ui.screens.testExport(listOf(entry))
        assertTrue(out, "\"sound\": \"CHIME\"" in out && "Sound: none, the phone is on vibrate" in out)
    }

    private var now = 10_000L
    private val files = SoundFiles(context)
    private fun exists(name: String) = File(files.uri(name).path!!).exists()
    private fun keep(size: Int = 10) = files.keep(ByteArrayInputStream(ByteArray(size)))

    @Test fun `a copy has a name that says nothing and a size limit`() {
        val name = keep()!!
        assertTrue(exists(name))
        assertTrue(name.matches(Regex("[0-9a-f-]{36}")))
        assertNull(keep(SoundFiles.MAX_BYTES.toInt() + 1))
        assertNull(keep(0))
        assertNotNull(keep(SoundFiles.MAX_BYTES.toInt()))
        assertEquals(2, File(context.filesDir, "sounds").list()!!.size)
    }

    @Test fun `copies nobody has are deleted once changed or their person is gone`() = runBlocking {
        val repository = FakeRepository()
        val mine = keep()!!
        val other = keep()!!
        val id = repository.saveContact(RAHUL.chose(PingSound.FILE, mine))
        files.tidy(repository)
        assertTrue(exists(mine))
        assertFalse(exists(other))
        repository.deleteContact(id)
        files.tidy(repository, SoundFiles.DAY)
        assertTrue("kept at a start with nobody saved", exists(mine))
        files.tidy(repository)
        assertFalse(exists(mine))
    }
}
