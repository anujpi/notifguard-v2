package com.anuj.notifguard.service

import com.anuj.notifguard.core.PingSound
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TonesTest {
    private val built = PingSound.entries - setOf(PingSound.DEFAULT, PingSound.PHONE, PingSound.FILE, PingSound.NONE)
    private val step = Tones.RATE / 20

    /** Loudness and pitch in each twentieth of a second, over one second. Pitch is in octaves, 0 where quiet. */
    private fun print(sound: PingSound): List<Pair<Double, Double>> {
        val pcm = Tones.render(sound)
        val peak = pcm.maxOf { abs(it.toInt()) }.toDouble()
        return (0 until 20).map { bin ->
            val part = DoubleArray(step) { pcm.getOrNull(bin * step + it)?.toDouble()?.div(peak) ?: 0.0 }
            val loud = sqrt(part.sumOf { it * it } / step)
            val crossings = (1 until step).count { (part[it - 1] < 0) != (part[it] < 0) }
            loud to if (loud < 0.03) 0.0 else log2(1 + crossings * 10.0 / 100)
        }
    }

    /** How many times it strikes: rises in loudness out of near quiet. */
    private fun strikes(sound: PingSound): Int {
        val pcm = Tones.render(sound)
        val window = Tones.RATE / 100
        val loud = pcm.toList().chunked(window).map { part -> part.maxOf { abs(it.toInt()) } }
        return loud.indices.count { loud[it] > 3000 && (it == 0 || loud[it] > loud[it - 1] * 2 + 500) }
    }

    @Test fun `each is short, audible, unclipped and ends silent`() {
        assertEquals(10, built.size)
        for (sound in built) {
            val pcm = Tones.render(sound)
            assertTrue("$sound ${pcm.size}", pcm.size in Tones.RATE / 5 until Tones.RATE)
            val peak = pcm.maxOf { abs(it.toInt()) }
            assertTrue("$sound peak $peak", peak in 6000..30_000)
            assertEquals("$sound", 0, pcm.first().toInt())
            assertEquals("$sound", 0, pcm.last().toInt())
        }
    }

    @Test fun `no two have the same shape of rhythm and pitch`() {
        val prints = built.associateWith(::print)
        for (a in built) for (b in built) {
            if (a.ordinal >= b.ordinal) continue
            val apart = prints.getValue(a).zip(prints.getValue(b)).sumOf { (x, y) -> abs(x.first - y.first) * 4 + abs(x.second - y.second) } / 20
            assertTrue("$a and $b: $apart", apart > 0.3)
        }
    }

    @Test fun `the ones told by their rhythm strike that many times`() {
        assertEquals(2, strikes(PingSound.KNOCK))
        assertEquals(3, strikes(PingSound.MARIMBA))
        assertEquals(4, strikes(PingSound.BLIP))
    }

    @Test fun `rise goes up and fall goes down`() {
        fun pitches(sound: PingSound) = print(sound).map { it.second }.filter { it > 0 }
        pitches(PingSound.RISE).let { assertTrue("$it", it.last() > it.first() + 1) }
        pitches(PingSound.FALL).let { assertTrue("$it", it.last() < it.first() - 1) }
    }
}
