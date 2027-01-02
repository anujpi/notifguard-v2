package com.anuj.notifguard.service

import android.app.Notification
import android.app.NotificationChannel
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.service.notification.StatusBarNotification

/** One prepared sound. */
internal interface Tone {
    fun play()
    fun stop()
}

internal fun tone(context: Context, uri: Uri, attributes: AudioAttributes, looping: Boolean = false): Tone? {
    val ringtone = RingtoneManager.getRingtone(context, uri) ?: return null
    ringtone.audioAttributes = attributes
    ringtone.isLooping = looping
    return object : Tone {
        override fun play() = ringtone.play()
        override fun stop() = ringtone.stop()
    }
}

/** One sound at a time on the alarm stream, which is heard with the ringer off. */
internal interface AlarmOutput {
    /** Stops by itself after [millis], or when he is on a call. */
    fun play(uri: Uri, looping: Boolean, millis: Long)
    fun stop()
}

internal class DeviceAlarmOutput(private val context: Context) : AlarmOutput {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val handler by lazy { Handler(HandlerThread("alarm").apply { start() }.looper) }
    private var tone: Tone? = null
    private var until = 0L

    private val watch = object : Runnable {
        override fun run() {
            val talking = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION
            if (talking || SystemClock.uptimeMillis() >= until) end() else handler.postDelayed(this, LOOK)
        }
    }

    override fun play(uri: Uri, looping: Boolean, millis: Long) {
        handler.post {
            runCatching {
                end()
                tone = tone(context, uri, attributes, looping)?.also { it.play() }
                until = SystemClock.uptimeMillis() + millis
                handler.postDelayed(watch, LOOK)
            }
        }
    }

    override fun stop() {
        handler.post { runCatching { end() } }
    }

    private fun end() {
        handler.removeCallbacks(watch)
        tone?.stop()
        tone = null
    }

    private companion object {
        const val LOOK = 500L
    }
}

/**
 * The guard asks Android to mute notification effects, and that mutes other apps' alarm-sound notifications too: a
 * clock alarm or a reminder whose sound belongs to its channel. Those are played here. An app that plays its own sound
 * gives its channel none, so there is nothing to double.
 */
class AlarmSound internal constructor(
    context: Context,
    private val output: AlarmOutput,
    private val clock: () -> Long,
) {
    constructor(context: Context) : this(context, DeviceAlarmOutput(context), SystemClock::elapsedRealtime)

    private val audio = context.getSystemService(AudioManager::class.java)
    /** When each notification was last heard, or seen already there. */
    private val heard = object : LinkedHashMap<String, Long>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>) = size > KEPT
    }
    private var playing: String? = null
    private var insisting = 0L

    /** Whether the guard's mute is on. Without it Android plays the sound itself. */
    var muted = false
        set(value) {
            field = value
            if (!value) hush()
        }

    /** Was in the shade before the listener connected, so it has had its turn. */
    fun old(key: String) {
        heard[key] = NEVER_NOW
    }

    fun posted(sbn: StatusBarNotification, channel: NotificationChannel, importance: Int, passesDnd: Boolean, private: Boolean) {
        if (!muted || private || !passesDnd || importance < 3 || !isAlarm(channel)) return
        if (audio.mode != AudioManager.MODE_NORMAL) return
        val n = sbn.notification
        if (groupedAway(sbn)) return
        val insistent = n.flags and Notification.FLAG_INSISTENT != 0
        val now = clock()
        val before = heard[sbn.key]
        if (before != null) {
            if (n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0 || insistent && before == NEVER_NOW) return
            // A ringing one is not started over by its own updates.
            if (before != NEVER_NOW && now - before < if (insistent) INSIST_MILLIS else AGAIN_MILLIS) return
        }
        // A short one does not cut off one that is still ringing.
        if (!insistent && now < insisting) return
        heard[sbn.key] = now
        playing = sbn.key
        insisting = if (insistent) now + INSIST_MILLIS else 0
        output.play(channel.sound, insistent, if (insistent) INSIST_MILLIS else ONCE_MILLIS)
    }

    fun gone(key: String) {
        heard.remove(key)
        if (key == playing) hush()
    }

    private fun hush() {
        if (playing == null) return
        playing = null
        insisting = 0
        output.stop()
    }

    private fun groupedAway(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification
        if (n.group == null) return false
        val summary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0
        return n.groupAlertBehavior == if (summary) Notification.GROUP_ALERT_CHILDREN else Notification.GROUP_ALERT_SUMMARY
    }

    companion object {
        fun isAlarm(channel: NotificationChannel?): Boolean =
            channel?.sound?.let { it != Uri.EMPTY } == true && channel.audioAttributes?.usage == AudioAttributes.USAGE_ALARM

        private const val NEVER_NOW = -1L
        private const val INSIST_MILLIS = 3 * 60_000L
        private const val ONCE_MILLIS = 30_000L
        private const val AGAIN_MILLIS = 5_000L
        private const val KEPT = 100
    }
}
