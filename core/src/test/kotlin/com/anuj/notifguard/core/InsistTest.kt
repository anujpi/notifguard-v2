package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InsistTest {
    private val parser = DefaultNotificationParser()
    private val insist = Insist()
    private val minute = 60_000L

    private fun ring(at: Long, raw: RawNotification = Samples.ringing()) = insist.heard(1, parser.parse(raw), at)
    private fun missed(at: Long, title: String = "Missed call", raw: RawNotification = Samples.missedCall(title = title)) =
        insist.heard(1, parser.parse(raw), at)

    private val key = Samples.ringing().key

    @Test fun `one call posted again and again counts once`() {
        repeat(30) { assertFalse(ring(it * 1000L)) }
    }

    @Test fun `ringing, then missed, then a second app's card is one call`() {
        assertFalse(ring(0))
        assertFalse(ring(500, Samples.waCall()))
        assertFalse(missed(20_000))
        insist.gone(key, 25_000)
        insist.gone(Samples.waCall().key, 25_000)
        assertFalse(missed(26_000, raw = Samples.waCall(missed = true)))
    }

    @Test fun `ringing a second time is the second call`() {
        assertFalse(ring(0))
        insist.gone(key, 20_000)
        assertFalse(missed(20_500))
        assertTrue(ring(minute))
        // And its own updates and missed card add nothing.
        assertFalse(ring(minute + 1000))
        insist.gone(key, minute + 20_000)
        assertFalse(missed(minute + 21_000, "2 missed calls"))
    }

    @Test fun `a card taken down and put up at once is the same ring`() {
        assertFalse(ring(0))
        insist.gone(key, 5_000)
        assertFalse(ring(5_500))
    }

    @Test fun `two missed calls, with no ringing seen`() {
        assertFalse(missed(0))
        assertFalse(missed(2 * minute))
        assertTrue(missed(3 * minute, "2 missed calls"))
    }

    @Test fun `calls far apart do not add up`() {
        assertFalse(ring(0))
        insist.gone(key, 10_000)
        assertFalse(ring(11 * minute))
    }

    @Test fun `once in fifteen minutes, for each person`() {
        fun call(at: Long, who: Long = 1): Boolean {
            val rang = insist.heard(who, parser.parse(Samples.ringing()), at)
            insist.gone(key, at + 10_000)
            return rang
        }
        assertEquals(listOf(false, true, false, false), listOf(call(0), call(minute), call(2 * minute), call(3 * minute)))
        assertEquals(listOf(false, true), listOf(call(4 * minute, who = 2), call(5 * minute, who = 2)))
        assertFalse(call(17 * minute))
        assertTrue(call(18 * minute))
    }

    @Test fun `after they have talked it starts afresh`() {
        ring(0)
        insist.answered(1)
        assertFalse(ring(minute))
    }

    @Test fun `a call under way or being made is not ringing`() {
        val ringing = Samples.waCall()
        assertFalse(Insist.talking(ringing))
        assertTrue(Insist.talking(ringing.copy(text = "Ongoing voice call")))
        assertTrue(Insist.talking(ringing.copy(text = "Calling…")))
        assertTrue(Insist.talking(ringing.copy(extras = mapOf("android.callType" to "2"))))
        assertFalse(Insist.talking(ringing.copy(extras = mapOf("android.callType" to "1"))))
    }
}
