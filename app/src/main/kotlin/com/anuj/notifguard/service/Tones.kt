package com.anuj.notifguard.service

import com.anuj.notifguard.core.PingSound
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** The two built-in pings, synthesised so the app ships no audio files. */
object Tones {
    const val RATE = 44_100

    private class Partial(val ratio: Double, val level: Double, val decay: Double)

    private class Note(val start: Double, val frequency: Double, val level: Double)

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
        else -> ShortArray(0)
    }

    private fun mix(seconds: Double, attack: Double, partials: List<Partial>, notes: List<Note>): ShortArray {
        val out = DoubleArray((seconds * RATE).toInt())
        for (note in notes) {
            val first = (note.start * RATE).toInt()
            for (i in first until out.size) {
                val t = (i - first).toDouble() / RATE
                val rise = min(1.0, t / attack)
                out[i] += note.level * rise * partials.sumOf {
                    it.level * exp(-it.decay * t) * sin(2 * PI * note.frequency * it.ratio * t)
                }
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
