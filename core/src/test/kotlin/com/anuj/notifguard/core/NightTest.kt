package com.anuj.notifguard.core

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NightTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private val rahul = Contact(1, "Rahul", nightFrom = 23, nightTo = 7)

    @Test fun `a night runs over midnight`() {
        assertNull(rahul.nightEnds(at("2027-01-01T22:59:59"), zone))
        assertEquals(at("2027-01-02T07:00:00"), rahul.nightEnds(at("2027-01-01T23:00:00"), zone))
        assertEquals(at("2027-01-02T07:00:00"), rahul.nightEnds(at("2027-01-02T06:59:59"), zone))
        assertNull(rahul.nightEnds(at("2027-01-02T07:00:00"), zone))
    }

    @Test fun `one that begins at midnight ends the same day`() {
        val late = rahul.copy(nightFrom = 0, nightTo = 8)
        assertNull(late.nightEnds(at("2027-01-01T23:59:00"), zone))
        assertEquals(at("2027-01-02T08:00:00"), late.nightEnds(at("2027-01-02T00:00:00"), zone))
    }

    @Test fun `plugged in by hand counts for that night only`() {
        val night = at("2027-01-02T01:00:00")
        assertEquals(false, rahul.standing(night, zone).enabled)
        val up = rahul.copy(upUntil = rahul.nightEnds(night, zone))
        assertEquals(true, up.standing(night, zone).enabled)
        assertEquals(false, up.standing(at("2027-01-02T23:30:00"), zone).enabled)
    }

    @Test fun `somebody switched off stays off in the morning`() {
        val off = rahul.switched(false)
        assertEquals(off, off.standing(at("2027-01-02T01:00:00"), zone))
        assertEquals(off, off.standing(at("2027-01-02T12:00:00"), zone))
    }

    @Test fun `a private person is hidden at every hour`() =
        assertEquals(true, rahul.copy(tier = Tier.PRIVATE).standing(at("2027-01-02T01:00:00"), zone).enabled)

    @Test fun `off for an hour that ends in a night is off for an hour`() {
        val evening = at("2027-01-01T22:30:00")
        val off = rahul.turned(false, evening, at("2027-01-01T23:30:00"), zone)
        assertEquals(false, off.standing(at("2027-01-01T23:10:00"), zone).enabled)
        assertEquals(true, off.standing(at("2027-01-01T23:31:00"), zone).enabled)
        assertEquals(false, off.standing(at("2027-01-02T23:31:00"), zone).enabled)
    }

    @Test fun `whoever is off makes no sound even in an app that may, and waits in the Inbox if it is for a while`() {
        val allowed = GuardSettings(allowedPackages = setOf(AppNames.WHATSAPP))
        fun decide(contact: Contact, settings: GuardSettings = allowed) = DefaultGuardEngine().decide(Samples.waDm(), listOf(contact), settings)
        assertEquals(AlertKind.DEFAULT, decide(Samples.rahul.copy(enabled = false, handles = emptyList(), name = "Somebody else")).alert)
        decide(Samples.rahul.copy(enabled = false)).let {
            assertEquals(AlertKind.NONE, it.alert)
            assertEquals(null, it.contact)
        }
        decide(Samples.rahul.copy(enabled = false, backAt = Long.MAX_VALUE)).let {
            assertEquals(AlertKind.NONE, it.alert)
            assertEquals(false, it.showBanner)
            assertEquals(StoreIn.INBOX, it.storeIn)
            assertEquals(Shade.KEEP, it.shade)
        }
        assertEquals(Shade.CANCEL, decide(Samples.rahul.copy(enabled = false, backAt = Long.MAX_VALUE), GuardSettings(othersMode = OthersMode.TUCK_AWAY)).shade)
    }
}
