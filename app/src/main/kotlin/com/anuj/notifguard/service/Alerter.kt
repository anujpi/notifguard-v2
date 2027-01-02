package com.anuj.notifguard.service

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred

/**
 * What his people are heard and felt as. Not as a notification: while the guard is on Android mutes every sound and
 * vibration of that kind, whoever makes it, this app too. Ring sounds and requests to talk are not part of that mute.
 */
internal val pingAudio: AudioAttributes get() = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
    .build()

/** The speaker and the motor. */
interface AlertOutput {
    fun sound(sound: PingSound)

    /** His own choice for somebody, [ref] saying which. [otherwise] is heard if it can't be played any more. */
    fun chosen(sound: PingSound, ref: String?, otherwise: PingSound) = sound(sound)

    /** Cuts off a chosen sound that is still playing. */
    fun stopSound() = Unit

    /** What came of the last sound asked for, for the debug log. */
    val outcome: Deferred<String>? get() = null

    fun vibrate(vibration: PingVibration)
    fun ring() {}
    fun hush() {}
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
    private var rungFor: String? = null
    private var said: Deferred<String>? = null

    override val quiet: String? get() {
        val filter = notifications.currentInterruptionFilter
        val ringer = audio.ringerMode
        return when {
            filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN -> DISTURB
            ringer == AudioManager.RINGER_MODE_SILENT -> SILENT
            ringer != AudioManager.RINGER_MODE_NORMAL -> "the phone is on vibrate"
            audio.mode != AudioManager.MODE_NORMAL -> "a call is on"
            else -> null
        }
    }

    @Synchronized
    override fun takeSaid(): Deferred<String>? = said.also { said = null }

    override val inCall: Boolean get() = audio.mode.let { it == AudioManager.MODE_IN_CALL || it == AudioManager.MODE_IN_COMMUNICATION }

    @Synchronized
    override fun ringThrough(key: String) {
        val filter = notifications.currentInterruptionFilter
        // Total silence is total.
        if (filter == NotificationManager.INTERRUPTION_FILTER_NONE || inCall) return
        // With the ringer on and nothing held back, the call itself is heard.
        val heard = audio.ringerMode == AudioManager.RINGER_MODE_NORMAL &&
            (filter == NotificationManager.INTERRUPTION_FILTER_ALL || filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN)
        if (heard) return
        rungFor = key
        output.ring()
    }

    @Synchronized
    override fun hush(key: String?) {
        if (rungFor == null || key != null && key != rungFor) return
        rungFor = null
        output.hush()
    }

    override fun ping(contact: Contact) = play(contact.id, contact.vibration, contact.heardSound) { hear(contact) }

    override fun preview(contact: Contact) = play(null, contact.vibration, contact.heardSound) {
        output.stopSound()
        hear(contact)
    }

    override fun pingDefault() = play(DEFAULT_ID, PingVibration.DOUBLE, PingSound.DEFAULT) { output.sound(PingSound.DEFAULT) }

    private fun hear(contact: Contact) = when (val sound = contact.heardSound) {
        PingSound.NONE -> Unit
        PingSound.PHONE, PingSound.FILE -> output.chosen(
            sound,
            contact.soundRef,
            if (contact.tier == Tier.PRIVATE) PingSound.NONE else PingSound.DEFAULT,
        )
        else -> output.sound(sound)
    }

    /** [id] is who it is for, whose pings are kept apart in time; null is a try he asked for, which always plays. */
    @Synchronized
    private fun play(id: Long?, vibration: PingVibration, sound: PingSound, hear: () -> Unit) {
        fun none(why: String) {
            said = CompletableDeferred("Sound: none, $why")
        }
        val quiet = quiet
        // On vibrate, or on a call, it is still felt.
        if (quiet == DISTURB || quiet == SILENT) return none(quiet)
        val now = clock()
        if (id != null) {
            val previous = last[id]
            if (previous != null && now - previous < MIN_GAP) return none("the last one was just before")
            last[id] = now
        }
        if (quiet != null) {
            none(quiet)
        } else if (sound == PingSound.NONE) {
            none("none is chosen for them")
        } else {
            hear()
            said = output.outcome
        }
        if (vibration != PingVibration.NONE) output.vibrate(vibration)
    }

    private companion object {
        const val MIN_GAP = 1500L
        const val DEFAULT_ID = -1L
        const val DISTURB = "Do Not Disturb is on"
        const val SILENT = "the phone is on silent"
    }
}

class DeviceAlertOutput internal constructor(
    private val context: Context,
    private val alarm: AlarmOutput,
    /** Which sound the phone now plays for a notification, and how one is got ready. */
    private val defaultSound: () -> Uri?,
    private val open: (Uri, AudioAttributes) -> Tone?,
) : AlertOutput {
    constructor(context: Context) : this(
        context,
        DeviceAlarmOutput(context),
        { RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_NOTIFICATION) },
        { uri, attributes -> tone(context, uri, attributes) },
    )

    private val attributes = pingAudio
    private val audio = context.getSystemService(AudioManager::class.java)
    @Volatile override var outcome: Deferred<String>? = null
        private set
    private val files = SoundFiles(context)
    /** How a chosen sound is got ready, or null if it can't be. */
    internal var chosenTone: (Uri) -> Tone? = { soundTone(context, it, attributes) }
    private var own: Tone? = null
    private val stopOwn = Runnable {
        own?.stop()
        own = null
    }
    private val tones = HashMap<PingSound, ShortArray>()
    /** Getting a ringtone ready reads the media store, which is too slow for the main thread. */
    private val thread = HandlerThread("ping").apply { start() }
    private val player = Handler(thread.looper)
    internal val playing: Looper get() = thread.looper
    private var prepared: Pair<Uri, Tone>? = null

    init {
        player.post { runCatching { ready() } }
    }

    /** The phone's sound as it is now, made again only when he has changed it. */
    private fun ready(): Tone? {
        val uri = defaultSound()
        prepared?.let { (had, tone) ->
            if (had == uri) return tone
            tone.stop()
        }
        prepared = uri?.let { open(it, attributes)?.let { tone -> it to tone } }
        return prepared?.second
    }

    override fun ring() {
        val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        alarm.play(uri, true, RING_MILLIS)
    }

    override fun hush() = alarm.stop()

    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    override fun sound(sound: PingSound) {
        asked {
            stopOwn()
            play(sound)
        }
    }

    override fun chosen(sound: PingSound, ref: String?, otherwise: PingSound) {
        asked {
            stopOwn()
            val uri = ref?.let { if (sound == PingSound.FILE) files.uri(it) else Uri.parse(it) }
            val tone = uri?.let { runCatching { chosenTone(it)?.also(Tone::play) }.getOrNull() }
            if (tone == null) {
                "the chosen one can't be played, " + if (otherwise == PingSound.NONE) "nothing instead" else "instead: ${play(otherwise)}"
            } else {
                own = tone
                player.postDelayed(stopOwn, CHOSEN_MILLIS)
                played()
            }
        }
    }

    /** Off the main thread, and [outcome] gets what [work] says came of it. */
    private fun asked(work: () -> String) {
        val told = CompletableDeferred<String>()
        outcome = told
        player.post { told.complete("Sound: " + runCatching(work).getOrElse { "failed, ${it.javaClass.simpleName}" }) }
    }

    private fun played() = "played, ring volume ${audio.getStreamVolume(AudioManager.STREAM_RING)} of ${audio.getStreamMaxVolume(AudioManager.STREAM_RING)}"

    override fun stopSound() {
        player.post { runCatching { stopOwn() } }
    }

    private fun stopOwn() {
        player.removeCallbacks(stopOwn)
        stopOwn.run()
    }

    private fun play(sound: PingSound): String {
        if (sound == PingSound.DEFAULT) {
            val tone = ready() ?: return "none, the phone's own notification sound is off or can't be read"
            tone.stop()
            tone.play()
        } else {
            val pcm = tones.getOrPut(sound) { Tones.render(sound) }
            if (pcm.isEmpty()) return "none"
            playTone(pcm)
        }
        return played()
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
        player.postDelayed({ track.release() }, pcm.size * 1000L / Tones.RATE + 200)
    }

    override fun vibrate(vibration: PingVibration) {
        val motor = vibrator?.takeIf { it.hasVibrator() } ?: return
        val (timings, amplitudes) = vibration.waveform ?: return
        runCatching {
            val effect = VibrationEffect.createWaveform(timings, amplitudes, -1)
            if (Build.VERSION.SDK_INT >= 33) {
                motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_COMMUNICATION_REQUEST))
            } else {
                @Suppress("DEPRECATION")
                motor.vibrate(effect, pingBuzz)
            }
        }
    }
}

/** As [pingAudio], for the motor before Android 13. A ring would also wait for "Vibrate while ringing". */
private val pingBuzz: AudioAttributes get() = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_REQUEST)
    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
    .build()

private const val RING_MILLIS = 20_000L
private const val CHOSEN_MILLIS = 6_000L

/** Milliseconds of each step and how hard the motor runs in it, 0..255. The editor draws the same numbers. */
val PingVibration.waveform: Pair<LongArray, IntArray>?
    get() = when (this) {
        PingVibration.TICK -> longArrayOf(0, 28) to intArrayOf(0, 180)
        PingVibration.DOUBLE -> longArrayOf(0, 40, 90, 40) to intArrayOf(0, 200, 0, 255)
        PingVibration.HEARTBEAT -> longArrayOf(0, 45, 110, 70, 420, 45, 110, 70) to intArrayOf(0, 140, 0, 255, 0, 120, 0, 220)
        PingVibration.LONG -> longArrayOf(0, 90, 0, 260) to intArrayOf(0, 90, 0, 210)
        PingVibration.NONE -> null
    }
