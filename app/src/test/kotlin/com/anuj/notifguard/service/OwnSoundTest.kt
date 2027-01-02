package com.anuj.notifguard.service

import android.app.NotificationManager
import android.content.Context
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
