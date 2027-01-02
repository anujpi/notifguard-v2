package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LikenessTest {
    private val rahul = Contact(1, "Rahul", handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Rahul Sharma")))
    private val gang = Contact(2, "College Gang 🎓", ContactKind.GROUP)
    private val priya = Contact(3, "Priya Nair", tier = Tier.PRIVATE)
    private val all = listOf(rahul, gang, priya)

    private fun like(name: String, group: Boolean = false) = Likeness.of(name, group, all).map { it.name }

    @Test fun `a shared word, whatever its case, accents or emoji`() {
        listOf("Rahul S", "RAHUL", "Rāhul🔥", "rahul.sh", "Rahul's new number", "❤️Rahul❤️", "𝐑𝐚𝐡𝐮𝐥").forEach { assertEquals(it, listOf("Rahul"), like(it)) }
        listOf("Rahu", "Rahulll", "S", "Mehul").forEach { assertEquals(it, emptyList<String>(), like(it)) }
    }

    @Test fun `words many chats have say nothing`() {
        val people = listOf(Contact(1, "Aman bhai"), Contact(2, "Verma Sir"), Contact(3, "Dev 2027 college"))
        listOf("Rohit bhai", "Gupta sir", "Ma'am", "college 2027").forEach { assertEquals(it, emptyList<Contact>(), Likeness.of(it, false, people)) }
    }

    @Test fun `Hindi keeps its vowel signs`() {
        val people = listOf(Contact(1, "राहुल"))
        assertEquals(people, Likeness.of("राहुल भाई", false, people))
        assertEquals(emptyList<Contact>(), Likeness.of("रहल", false, people))
    }

    @Test fun `groups only with groups`() {
        val trek = Contact(4, "Trek Rahul", ContactKind.GROUP)
        assertEquals(listOf(trek), Likeness.of("Rahul fans", true, all + trek))
        assertEquals(listOf(rahul), Likeness.of("Rahul S", false, all + trek))
        assertEquals(emptyList<String>(), like("Rahul fans", group = true))
    }

    @Test fun `never anybody private`() {
        listOf("Priya", "Priya Nair", "Nair").forEach { assertEquals(emptyList<String>(), like(it)) }
    }

    @Test fun `once linked, the next message from the new chat is a picked one`() {
        val number = "919999900000@s.whatsapp.net"
        val raw = Samples.waDm().let { it.copy(title = "Rahul S", shortcutId = number, messages = it.messages.map { m -> m.copy(sender = RawPerson("Rahul S")) }, people = emptyList()) }
        val engine = DefaultGuardEngine()
        val before = engine.decide(raw, listOf(Samples.rahul), GuardSettings(), emptyList(), false)
        assertEquals(null, before.contact)
        val linked = Samples.rahul.linking(listOf(Handle(AppNames.WHATSAPP, HandleType.SHORTCUT_ID, number)))
        val after = DefaultGuardEngine().decide(raw, listOf(linked), GuardSettings(), emptyList(), false)
        assertEquals("picked-direct", after.reason)
        assertEquals(linked, after.contact)
    }
}
