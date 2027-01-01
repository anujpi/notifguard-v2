package com.anuj.notifguard.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** WhatsApp on a real phone: an "@lid" chat id, and only a link into the contacts for who wrote. */
class ContactLinkTest {
    private val engine = DefaultGuardEngine()
    private val link = "content://com.android.contacts/contacts/lookup/0r7-3F2D/7"
    private val raw = RawJson.decode(
        Json.parseToJsonElement(javaClass.getResource("/samples/whatsapp_dm_lid_contact_link.json")!!.readText())
            .jsonObject.getValue("raw").toString(),
    )

    private fun saved(vararg numbers: String) = raw.withPhones { if (it == link) numbers.toList() else emptyList() }

    private fun roommate(number: String, tier: Tier = Tier.PICKED) =
        Contact(7, "Roomie", tier = tier, handles = listOf(Handle(AppNames.WHATSAPP, HandleType.PHONE, number)))

    private fun reason(raw: RawNotification, contact: Contact) =
        DefaultGuardEngine().decide(raw, listOf(contact), GuardSettings()).reason

    @Test
    fun `a number handle matches through the saved contact, however either is written`() {
        for (typed in listOf("+91 98765 43210", "9876543210", "098765-43210")) {
            for (stored in listOf("+919876543210", "98765 43210", "9876543210")) {
                assertEquals("$typed vs $stored", "picked-direct", reason(saved("+91 11111 22222", stored), roommate(typed)))
            }
        }
    }

    @Test
    fun `without the lookup, or with another number, it is a stranger`() {
        assertEquals("silenced", reason(raw, roommate("+91 98765 43210")))
        assertEquals("silenced", reason(saved("+919876543211"), roommate("+91 98765 43210")))
    }

    @Test
    fun `the digits of a hidden id are never a number`() {
        // Its last ten, its first ten after the country code, and all of it.
        for (digits in listOf("2345678001", "9812345678", "919812345678001")) {
            assertEquals(digits, "silenced", reason(raw, roommate(digits)))
            assertEquals(digits, "silenced", reason(saved("+919876543210"), roommate(digits)))
        }
        assertNull(TextCleaner.phone("919812345678001@lid"))
        val private = roommate("23456 78001", Tier.PRIVATE)
        val logged = raw.copy(extras = mapOf("chat" to "919812345678001@lid"))
        assertEquals(logged, engine.redactForLog(logged, listOf(private)))
    }

    @Test
    fun `the private person is hidden by number and leaves none in the log`() {
        val private = roommate("+91 98765 43210", Tier.PRIVATE)
        val known = saved("+919876543210")
        val decision = engine.decide(known, listOf(private), GuardSettings())
        assertEquals(Shade.CANCEL, decision.shade)
        assertEquals(StoreIn.VAULT, decision.storeIn)
        val log = RawJson.encode(engine.redactForLog(known, listOf(private)))
        listOf("Aarav", "98765", "lookup", "dinner").forEach { assertFalse("$it in $log", it in log) }
    }

    @Test
    fun `in a group the private person is known by number, and masked in the log`() {
        val group = Samples.waGroup(group = "Trek", sender = "Aarav Hostel", text = "secret").let { g ->
            g.copy(messages = g.messages.map { it.copy(sender = it.sender!!.copy(uri = link)) })
        }.withPhones { listOf("+919876543210") }
        val log = RawJson.encode(engine.redactForLog(group, listOf(roommate("9876543210", Tier.PRIVATE))))
        assertFalse(log, "98765" in log || "lookup" in log)
        assertTrue(engine.decide(group, listOf(roommate("9876543210").copy(includeGroups = true)), GuardSettings()).showBanner)
    }

    @Test
    fun `other people's looked-up numbers are not written to the log or offered as links`() {
        val known = saved("+919876543210")
        val log = engine.redactForLog(known, emptyList())
        assertEquals("xxxxxxxxxxx10", log.people.single().phones.single())
        assertEquals(raw.messages, log.messages)
        val handles = DefaultIdentityMatcher().handlesFor(DefaultNotificationParser().parse(known))
        assertTrue(handles.none { it.type == HandleType.PHONE })
    }

    @Test
    fun `only contact links are looked up`() {
        val asked = mutableListOf<String>()
        raw.copy(people = listOf(RawPerson("A", uri = "tel:+919876543210"), RawPerson("B", uri = "mailto:a@b.c"), RawPerson("C"), RawPerson(uri = link)))
            .withPhones { asked += it; emptyList() }
        assertEquals(listOf(link), asked)
    }
}
