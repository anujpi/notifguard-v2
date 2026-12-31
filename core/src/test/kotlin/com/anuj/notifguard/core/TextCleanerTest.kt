package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextCleanerTest {
    @Test
    fun `names compare equal after cleaning`() {
        listOf(
            "Rahul", "  rahul ", "RAHUL", "~Rahul", "~ Rahul", "\u200ERahul\u200F", "Ra\u200Bhul",
            "\u2068Rahul\u2069", "Rahul (2 messages)", "Rahul (1 message)", "Rahul (3 new messages)",
            "Ｒａｈｕｌ",
        ).forEach { assertEquals(it, "rahul", TextCleaner.key(it)) }
    }

    @Test
    fun `variation selectors and odd spaces are ignored`() {
        assertEquals(TextCleaner.key("Priya ❤"), TextCleaner.key("Priya\u00A0 ❤\uFE0F"))
    }

    @Test
    fun `a bare number in brackets is part of the name`() {
        assertEquals("batch (2)", TextCleaner.key("Batch (2)"))
    }

    @Test
    fun `counter before a sender suffix is removed`() {
        assertEquals("College Gang: Rahul", TextCleaner.display("College Gang (3 messages): Rahul"))
    }

    @Test
    fun `display keeps case and emoji joiners`() {
        assertEquals("Fam 👨\u200D👩\u200D👧", TextCleaner.display("\u200EFam 👨\u200D👩\u200D👧"))
    }

    @Test
    fun `phones compare on the last ten digits`() {
        listOf("+91 98765 43210", "098765-43210", "(987) 654 3210", "9876543210", "tel:+919876543210")
            .forEach { assertEquals(it, "9876543210", TextCleaner.phone(it)) }
    }

    @Test
    fun `text that is not a whole phone number is no phone`() {
        listOf("Rahul 9876543210", "123456", "hello", "", null)
            .forEach { assertNull(it, TextCleaner.phone(it)) }
    }

    @Test
    fun `only personal chat ids carry a number`() {
        assertEquals("9876543210", TextCleaner.jidPhone("919876543210@s.whatsapp.net"))
        assertNull(TextCleaner.jidPhone("120363021234567890@g.us"))
        assertNull(TextCleaner.jidPhone("123456789012345@lid"))
    }

    @Test
    fun `hidden-number ids are not phone numbers`() {
        assertEquals(null, TextCleaner.jidPhone("919876543210345@lid"))
        assertEquals(null, TextCleaner.jidPhone("919876543210-1400000000@g.us"))
    }
}
