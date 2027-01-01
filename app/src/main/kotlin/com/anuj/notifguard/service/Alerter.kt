package com.anuj.notifguard.service

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.anuj.notifguard.PingPlayer
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.PingSound
import com.anuj.notifguard.core.PingVibration
import com.anuj.notifguard.core.Tier

/** The speaker and the motor. */
interface AlertOutput {
    fun sound(sound: PingSound)
    fun vibrate(vibration: PingVibration)
}

/** Decides what may be heard or felt right now. */
class Alerter(
    context: Context,
    private val output: AlertOutput = DeviceAlertOutput(context.applicationContext),
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) : PingPlayer {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val last = HashMap<Long, Long>()

    override fun ping(contact: Contact) {
        val sound = if (contact.tier == Tier.PRIVATE) PingSound.NONE else contact.sound
        play(contact.id, sound, contact.vibration)
    }

    override fun pingDefault() = play(DEFAULT_ID, PingSound.DEFAULT, PingVibration.DOUBLE)

    @Synchronized
    private fun play(id: Long, sound: PingSound, vibration: PingVibration) {
        val filter = notifications.currentInterruptionFilter
        val disturb = filter == NotificationManager.INTERRUPTION_FILTER_ALL ||
            filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        val ringer = audio.ringerMode
        if (!disturb || ringer == AudioManager.RINGER_MODE_SILENT) return
        val now = clock()
        val previous = last[id]
        if (previous != null && now - previous < MIN_GAP) return
        last[id] = now
        val inCall = audio.mode != AudioManager.MODE_NORMAL
        if (ringer == AudioManager.RINGER_MODE_NORMAL && !inCall && sound != PingSound.NONE) output.sound(sound)
        if (vibration != PingVibration.NONE) output.vibrate(vibration)
    }

    private companion object {
        const val MIN_GAP = 1500L
        const val DEFAULT_ID = -1L
    }
}

class DeviceAlertOutput(private val context: Context) : AlertOutput {
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val handler = Handler(Looper.getMainLooper())
    private val tones = HashMap<PingSound, ShortArray>()
    private var ringtone: Ringtone? = null

    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    override fun sound(sound: PingSound) {
        runCatching {
            when (sound) {
                PingSound.DEFAULT -> {
                    ringtone?.stop()
                    val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                    ringtone = RingtoneManager.getRingtone(context, uri)?.also {
                        it.audioAttributes = attributes
                        it.play()
                    }
                }
                PingSound.SOFT, PingSound.BELL -> playTone(tones.getOrPut(sound) { Tones.render(sound) })
                PingSound.NONE -> Unit
            }
        }
    }

    private fun playTone(pcm: ShortArray) {
        val format = AudioFormat.Builder()
            .setSampleRate(Tones.RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
        track.write(pcm, 0, pcm.size)
        track.play()
        handler.postDelayed({ track.release() }, pcm.size * 1000L / Tones.RATE + 200)
    }

    override fun vibrate(vibration: PingVibration) {
        val motor = vibrator?.takeIf { it.hasVibrator() } ?: return
        val (timings, amplitudes) = vibration.waveform ?: return
        runCatching {
            val effect = VibrationEffect.createWaveform(timings, amplitudes, -1)
            if (Build.VERSION.SDK_INT >= 33) {
                motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION))
            } else {
                @Suppress("DEPRECATION")
                motor.vibrate(effect, attributes)
            }
        }
    }
}

/** Milliseconds of each step and how hard the motor runs in it, 0..255. The editor draws the same numbers. */
val PingVibration.waveform: Pair<LongArray, IntArray>?
    get() = when (this) {
        PingVibration.TICK -> longArrayOf(0, 28) to intArrayOf(0, 180)
        PingVibration.DOUBLE -> longArrayOf(0, 40, 90, 40) to intArrayOf(0, 200, 0, 255)
        PingVibration.HEARTBEAT -> longArrayOf(0, 45, 110, 70, 420, 45, 110, 70) to intArrayOf(0, 140, 0, 255, 0, 120, 0, 220)
        PingVibration.LONG -> longArrayOf(0, 90, 0, 260) to intArrayOf(0, 90, 0, 210)
        PingVibration.NONE -> null
    }
