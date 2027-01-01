package com.anuj.notifguard.core

import com.anuj.notifguard.core.Samples.her
import com.anuj.notifguard.core.Samples.rahul
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PseudonymsTest {
    private val made = Pseudonyms(::testHash)

    @Test
    fun `a name keeps its token and its shape wherever it is written`() {
        val group = made.raw(Samples.waGroup(group = "College Gang", sender = "Rahul", text = "Rahul here, code 482913"))
        val name = made.contact(rahul).name
        assertNotEquals("Rahul", name)
        assertEquals(5, name.length)
        assertTrue(name[0].isUpperCase() && name.drop(1).all { it.isLowerCase() })
        assertEquals(name, group.messages.single().sender!!.name)
        assertTrue(group.title!!.endsWith(": $name"))
        assertTrue(group.messages.single().text!!.startsWith("$name "))
        assertFalse("482913" in group.messages.single().text!!)
        assertEquals(group.conversationTitle, group.title!!.substringBeforeLast(": "))
    }

    @Test
    fun `a number written three ways still matches`() {
        fun person(value: String) = made.raw(Samples.waPlain(value, "x")).title!!
        val plain = person("98765 43210")
        val full = person("+91 98765 43210")
        val jid = made.raw(Samples.waDm(jid = "919876543210@s.whatsapp.net")).shortcutId!!
        assertNotEquals("98765 43210", plain)
        assertEquals(11, plain.length)
        assertTrue(full.endsWith(plain))
        assertEquals(TextCleaner.phone(full), TextCleaner.jidPhone(jid))
    }

    @Test
    fun `right to left text stays right to left and emoji are replaced`() {
        val raw = made.raw(Samples.waDm(name = "יעל", text = "مرحبا يا 🌴"))
        assertTrue(raw.title!!.all { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HEBREW })
        assertFalse("مرحبا" in raw.text!! || "🌴" in raw.text!!)
        assertTrue(raw.text!!.filter { it.isLetter() }.all { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.ARABIC })
    }

    @Test
    fun `nothing that was written survives`() {
        val secrets = listOf(
            "Priya", "priya_x", "Zebedee", "Quillon", "marmalade", "90000", "11111", "9000011111", "3069r1", "482913", "❤️",
        )
        val raw = RawNotification(
            key = "0|${Samples.WA}|1|919000011111@s.whatsapp.net|10100", packageName = Samples.WA, category = "msg",
            tag = "919000011111@s.whatsapp.net", groupKey = "0|${Samples.WA}|g:Zebedee", shortcutId = "919000011111@s.whatsapp.net",
            title = "Priya ❤️ (2 messages)", bigTitle = "Priya", text = "marmalade 482913", bigText = "marmalade",
            subText = "Quillon", summaryText = "Quillon", textLines = listOf("Priya: marmalade"), selfName = "Quillon",
            messages = listOf(RawMessage("marmalade", 5, RawPerson("Priya ❤️", "priya_x", "content://com.android.contacts/contacts/lookup/3069r1/1", listOf("9000011111")))),
            people = listOf(RawPerson("Zebedee", "9000011111", "tel:+919000011111")),
            extras = mapOf("android.hiddenConversationTitle" to "Zebedee", "n" to "9000011111"),
        )
        val out = RawJson.encodeSamples(
            listOf(made.sample(raw, listOf(her, rahul), GuardSettings(), false, listOf(raw), expect, "private-direct. Posted to here: 3 ms")),
        )
        secrets.forEach { assertFalse("$it in $out", out.contains(it, ignoreCase = true)) }
        assertFalse(out, out.contains("Rahul", ignoreCase = true))
        assertTrue("com.whatsapp" in out && "(2 messages)" in out && "Posted to here: 3 ms" in out)
    }

    @Test
    fun `with codes getting through, a shared code still reads as one`() {
        val raw = Samples.waDm(name = "Zed", text = "your OTP is 4821")
        val sample = made.sample(raw, emptyList(), GuardSettings(codesThrough = true), false, emptyList(), expect, "through-code")
        val text = sample.raw.messages.single().text!!
        assertTrue(text, OneTimeCode.isIn(text) && "4821" !in text)
    }

    private val expect = Expect("private-direct", "CANCEL", "PRIVATE", "private", "VAULT", "Priya")
}
