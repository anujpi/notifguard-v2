package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Channels, broadcasts and businesses that text by a sender header are not one person trying again. */
class MassSenderTest {
    private val urgent = GuardSettings(urgentThrough = true)

    private fun third(raw: (Long) -> RawNotification): Decision {
        val engine = DefaultGuardEngine()
        return (1L..3L).map { engine.decide(raw(it * 1000), emptyList(), urgent) }.last()
    }

    private fun chat(jid: String) = { at: Long -> Samples.waDm("News", "n$at", at, jid) }

    private fun sms(sender: String) = { at: Long ->
        Samples.waDm(sender, "n$at", at, null).copy(packageName = AppNames.GOOGLE_MESSAGES)
    }

    @Test
    fun `whatsapp channels and broadcasts never ring`() {
        assertNotEquals("through-urgent", third(chat("120363000000000001@newsletter")).reason)
        assertNotEquals("through-urgent", third(chat("status@broadcast")).reason)
    }

    @Test
    fun `sms sender headers never ring, a name or a number does`() {
        for (header in listOf("VM-HDFCBK", "AD-ICICIB-S", "JK-650001")) {
            assertNotEquals(header, "through-urgent", third(sms(header)).reason)
        }
        assertEquals("through-urgent", third(sms("Mum")).reason)
        assertEquals("through-urgent", third(sms("+91 91111 11111")).reason)
    }
}
