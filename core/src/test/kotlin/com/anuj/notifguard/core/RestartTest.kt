package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** The look over the shade after a restart leaves in it what had got through before. */
class RestartTest {
    private val settings = GuardSettings(urgentThrough = true, codesThrough = true, othersMode = OthersMode.TUCK_AWAY)

    private class Kept : UrgentKeys {
        val keys = HashSet<String>()
        override fun add(key: String) {
            keys += key
        }

        override fun contains(key: String) = key in keys
    }

    private fun engine(kept: UrgentKeys = UrgentKeys.NONE) = DefaultGuardEngine(urgentKeys = kept)

    private fun swept(raw: RawNotification, engine: DefaultGuardEngine = engine(), settings: GuardSettings = this.settings) =
        engine.decide(raw, emptyList(), settings, replay = true).shade

    private fun dm(at: Long) = Samples.waDm("Zed", "m$at", at, "911111111111@s.whatsapp.net")

    @Test
    fun `a code still showing is read again and left there`() {
        assertEquals(Shade.KEEP, swept(Samples.app(title = "Login", text = "OTP 5521")))
        assertEquals(Shade.KEEP, swept(Samples.waDm("Zed", "your OTP is 482913", jid = null)))
        assertEquals(Shade.CANCEL, swept(Samples.app(title = "Sale", text = "Rs 4999 only")))
        // Codes or not, what is never kept is never taken out.
        assertEquals(Shade.KEEP, swept(Samples.app(title = "Login", text = "OTP 5521"), settings = settings.copy(codesThrough = false)))
    }

    @Test
    fun `what got through for trying again is remembered by the next process`() {
        val kept = Kept()
        val before = engine(kept)
        (1L..3L).forEach { before.decide(dm(it * 1000), emptyList(), settings) }
        assertEquals(setOf(dm(0).key), kept.keys)
        assertEquals(Shade.KEEP, swept(dm(3000), engine(kept)))
        assertEquals(Shade.CANCEL, swept(dm(3000), engine()))
        assertEquals(Shade.CANCEL, swept(dm(3000), engine(kept), settings.copy(urgentThrough = false)))
    }
}
