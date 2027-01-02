package com.anuj.notifguard.core

import com.anuj.notifguard.core.Samples.everyone
import com.anuj.notifguard.core.Samples.gang
import com.anuj.notifguard.core.Samples.her
import com.anuj.notifguard.core.Samples.rahul
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class ModeEngineTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val idle = GuardSettings(codesThrough = true, urgentThrough = true)
    private val exam = idle.startFor(ModeId.EXAM, 60, 0)
    private val bank = Samples.waDm("VK-BANK", "482913 is your OTP", jid = null).copy(packageName = AppNames.GOOGLE_MESSAGES)

    private fun decide(raw: RawNotification, settings: GuardSettings, contacts: List<Contact> = everyone, now: Long = raw.postTime): Decision {
        val (people, effective) = settings.inMode(contacts, now, zone)
        return DefaultGuardEngine().decide(raw, people, effective, emptyList(), false)
    }

    @Test fun `outside the mode a picked person is as if switched off until it ends`() {
        val d = decide(Samples.waDm(), exam)
        assertEquals("off-for-now", d.reason)
        assertEquals(listOf(Shade.KEEP, AlertKind.NONE, false, StoreIn.INBOX), listOf(d.shade, d.alert, d.showBanner, d.storeIn))
        assertEquals(AlertKind.PICKED, decide(Samples.waDm(), exam, now = 3_600_000).alert)
    }

    @Test fun `whoever is named gets through, also in what others write to a named group`() {
        val named = listOf(rahul.copy(modes = setOf(ModeId.EXAM)), gang.copy(modes = setOf(ModeId.EXAM)))
        assertEquals(AlertKind.PICKED, decide(Samples.waDm(), exam, named).alert)
        assertEquals(AlertKind.PICKED, decide(Samples.waGroup(sender = "Anyone"), exam, named).alert)
        assertEquals(AlertKind.NONE, decide(Samples.waGroup(), exam).alert)
    }

    @Test fun `codes pass or wait as the mode says`() {
        assertEquals("through-code", decide(bank, idle).reason)
        assertEquals("silenced", decide(bank, exam).reason)
        assertEquals("through-code", decide(bank, idle.startFor(ModeId.LECTURE, 60, 0)).reason)
    }

    @Test fun `nothing about a private person changes with a mode`() {
        val sent = listOf(
            Samples.waDm("Priya ❤️", jid = null),
            Samples.waDm("Priya ❤️", "otp 123456", jid = null),
            Samples.waGroup("Trek", "Priya ❤️"),
            Samples.waGroup(sender = "Priya ❤️"),
            Samples.waSummary("Priya ❤️: hi", "Rahul: yo"),
            Samples.igLike(),
            Samples.waCall("Priya ❤️", missed = true),
        )
        var checked = 0
        for (hidden in listOf(her, her.copy(includeGroups = true))) {
            val people = everyone - her + hidden
            sent.forEach {
                val plain = decide(it, idle, people)
                if (plain.contact?.tier != Tier.PRIVATE) return@forEach
                // What is done for others in the same group may rest; what is done for them may not.
                assertEquals(it.key, plain.copy(asides = emptyList()), decide(it, exam, people).copy(asides = emptyList()))
                checked++
            }
        }
        assertEquals(true, checked >= 8)
    }

    @Test fun `somebody private who is switched off is treated the same too`() {
        val people = everyone - her + her.copy(enabled = false)
        val message = Samples.waDm("Priya ❤️", "otp 123456", jid = null)
        assertEquals(decide(message, idle, people), decide(message, exam, people))
    }

    @Test fun `a picked namesake who is resting doesn't turn into the private one`() {
        val namesake = Contact(9, "Priya", handles = listOf(Handle(Samples.WA, HandleType.SHORTCUT_ID, Samples.RAHUL_JID)))
        val message = Samples.waDm("Priya")
        val people = listOf(namesake, her.copy(name = "Priya"))
        assertEquals("picked-direct", decide(message, idle, people).reason)
        assertEquals("off-for-now", decide(message, exam, people).reason)
    }
}
