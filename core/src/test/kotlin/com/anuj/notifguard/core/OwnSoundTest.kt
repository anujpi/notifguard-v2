package com.anuj.notifguard.core

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnSoundTest {
    @Test fun `somebody saved as private before stays silent`() {
        val old = Json.decodeFromString(Contact.serializer(), """{"name":"P","tier":"PRIVATE","sound":"DEFAULT"}""")
        assertFalse(old.privateSound)
        assertEquals(PingSound.NONE, old.heardSound)
    }

    @Test fun `choosing a sound turns it on for a private person, and silent turns it off`() {
        val chosen = Contact(name = "P", tier = Tier.PRIVATE).chose(PingSound.CHIME)
        assertTrue(chosen.privateSound)
        assertEquals(PingSound.CHIME, chosen.heardSound)
        assertFalse(chosen.chose(PingSound.NONE).privateSound)
    }

    @Test fun `a picked person is heard as chosen and carries no private opt-in`() {
        val chosen = Contact(name = "R").chose(PingSound.PHONE, "content://a", "Tone")
        assertFalse(chosen.privateSound)
        assertEquals(PingSound.PHONE, chosen.heardSound)
        assertEquals("content://a", chosen.soundRef)
        assertEquals(null, chosen.chose(PingSound.BELL).soundRef)
    }
}
