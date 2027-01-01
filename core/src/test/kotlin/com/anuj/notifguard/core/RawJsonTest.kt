package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RawJsonTest {
    @Test
    fun `a shared sample says what was done and how long it took, and still reads back`() {
        val raw = RawNotification(key = "k", packageName = AppNames.WHATSAPP, id = 1, postTime = 5, title = "Hi")
        val text = RawJson.encode(raw, "private-direct. Posted to here: 12 ms. NotifGuard: 1 ms")
        assertTrue(text, "\"decision\": \"private-direct\"" in text && "\"Posted to here: 12 ms\"" in text)
        assertEquals(raw, RawJson.decode(text))
        assertEquals(listOf(raw), RawJson.decodeList(RawJson.encodeTold(listOf(raw to "summary"))))
    }
}
