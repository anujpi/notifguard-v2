package com.anuj.notifguard.service

import com.anuj.notifguard.core.PingSound
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** The built-in pings, synthesised so the app ships no audio files. Each has to be known by ear alone. */
object Tones {
    const val RATE = 44_100

    private class Partial(val ratio: Double, val level: Double, val decay: Double)

    /** [to] is where the pitch has slid to after [length] seconds. */
    private class Note(
        val start: Double,
        val frequency: Double,
        val level: Double,
        val to: Double = frequency,
        val length: Double = 1.0,
    )

    fun render(sound: PingSound): ShortArray = when (sound) {
        // A rising fourth on near-pure sines, like a felt mallet.
        PingSound.SOFT -> mix(
            seconds = 0.7,
            attack = 0.012,
            partials = listOf(Partial(1.0, 1.0, 7.0), Partial(2.0, 0.12, 12.0)),
            notes = listOf(Note(0.0, 659.25, 0.30), Note(0.13, 880.0, 0.34)),
        )
        // A small bell: a falling major third with the inharmonic overtones of struck metal.
        PingSound.BELL -> mix(
            seconds = 0.9,
            attack = 0.003,
            partials = listOf(Partial(1.0, 1.0, 5.0), Partial(2.76, 0.28, 9.0), Partial(5.4, 0.10, 18.0)),
            notes = listOf(Note(0.0, 1318.5, 0.24), Note(0.16, 1046.5, 0.28)),
        )
        // A drop of water: one very short note that jumps upwards.
        PingSound.DROP -> mix(
            seconds = 0.25,
            attack = 0.004,
            partials = listOf(Partial(1.0, 1.0, 16.0)),
            notes = listOf(Note(0.0, 380.0, 0.55, to = 1500.0, length = 0.16)),
        )
        // Two low, dead thuds, like knuckles on wood.
        PingSound.KNOCK -> mix(
            seconds = 0.45,
            attack = 0.002,
            partials = listOf(Partial(1.0, 1.0, 38.0), Partial(2.3, 0.4, 60.0), Partial(4.1, 0.15, 90.0)),
            notes = listOf(Note(0.0, 190.0, 0.55), Note(0.2, 170.0, 0.55)),
        )
        // Three notes climbing, each left ringing.
        PingSound.CHIME -> mix(
            seconds = 0.98,
            attack = 0.006,
            partials = listOf(Partial(1.0, 1.0, 3.0), Partial(2.0, 0.25, 5.0), Partial(3.0, 0.08, 8.0)),
            notes = listOf(Note(0.0, 783.99, 0.17), Note(0.22, 987.77, 0.17), Note(0.44, 1174.66, 0.19)),
        )
        // Three quick wooden notes: low, high, low.
        PingSound.MARIMBA -> mix(
            seconds = 0.65,
            attack = 0.003,
            partials = listOf(Partial(1.0, 1.0, 17.0), Partial(3.9, 0.3, 35.0)),
            notes = listOf(Note(0.0, 392.0, 0.5), Note(0.15, 587.33, 0.5), Note(0.3, 392.0, 0.5)),
        )
        // One long slide up.
        PingSound.RISE -> mix(
            seconds = 0.65,
            attack = 0.06,
            partials = listOf(Partial(1.0, 1.0, 0.8), Partial(2.0, 0.3, 1.5)),
            notes = listOf(Note(0.0, 300.0, 0.34, to = 1200.0, length = 0.6)),
        )
        // One long slide down, hollow like a reed.
        PingSound.FALL -> mix(
            seconds = 0.8,
            attack = 0.02,
            partials = listOf(Partial(1.0, 1.0, 1.5), Partial(3.0, 0.33, 2.0), Partial(5.0, 0.18, 2.5)),
            notes = listOf(Note(0.0, 880.0, 0.3, to = 220.0, length = 0.7)),
        )
        // A single low string.
        PingSound.PLUCK -> mix(
            seconds = 0.8,
            attack = 0.001,
            partials = (1..8).map { Partial(it.toDouble(), 1.0 / it, 4.0 + 3.0 * it) },
            notes = listOf(Note(0.0, 220.0, 0.36)),
        )
        // Four tiny high beeps.
        PingSound.BLIP -> mix(
            seconds = 0.4,
            attack = 0.002,
            partials = listOf(Partial(1.0, 1.0, 70.0), Partial(3.0, 0.2, 90.0)),
            notes = (0..3).map { Note(it * 0.09, 2093.0, 0.5) },
        )
        PingSound.DEFAULT, PingSound.PHONE, PingSound.FILE, PingSound.NONE -> ShortArray(0)
    }

    private fun mix(seconds: Double, attack: Double, partials: List<Partial>, notes: List<Note>): ShortArray {
        val out = DoubleArray((seconds * RATE).toInt())
        for (note in notes) {
            val first = (note.start * RATE).toInt()
            var phase = 0.0
            for (i in first until out.size) {
                val t = (i - first).toDouble() / RATE
                val rise = min(1.0, t / attack)
                out[i] += note.level * rise * partials.sumOf { it.level * exp(-it.decay * t) * sin(phase * it.ratio) }
                phase += 2 * PI * note.frequency * (note.to / note.frequency).pow(min(1.0, t / note.length)) / RATE
            }
        }
        // Fade the tail to zero so the cut-off never clicks.
        val fade = RATE / 20
        return ShortArray(out.size) {
            val tail = min(1.0, (out.size - 1 - it).toDouble() / fade)
            (out[it].coerceIn(-1.0, 1.0) * tail * Short.MAX_VALUE).toInt().toShort()
        }
    }
}
