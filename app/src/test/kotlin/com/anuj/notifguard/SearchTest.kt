package com.anuj.notifguard

import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.Searchable
import com.anuj.notifguard.ui.found
import com.anuj.notifguard.ui.marks
import com.anuj.notifguard.ui.search
import com.anuj.notifguard.ui.terms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    private fun entry(text: String, sender: String = "Sneha", group: String? = null, app: String = "WhatsApp", contact: com.anuj.notifguard.core.Contact? = null) =
        Searchable(StoredMessage(1, Box.INBOX, contact?.id, AppNames.WHATSAPP, group, sender, text, 0, true, "k"), contact, app)

    private fun finds(query: String, vararg entries: Searchable) = search(entries.toList(), terms(query)).size
    private fun marked(line: String, query: String) = marks(line, terms(query)).map { line.substring(it) }

    @Test fun `every word, in any order and any case`() {
        val e = entry("are you coming to the Library")
        assertEquals(1, finds("library COMING", e))
        assertEquals(0, finds("library going", e))
    }

    @Test fun `only from the start of a word`() {
        val e = entry("see you at the library, room(4b)")
        assertEquals(1, finds("lib", e))
        assertEquals(0, finds("rary", e))
        assertEquals(1, finds("4b", e))
    }

    @Test fun `sender, group, person and app count too`() {
        val e = entry("ok", sender = "Karan Malhotra", group = "Hostel B Wing", app = "Instagram", contact = Demo.college)
        listOf("malh", "hostel wing", "college", "insta", "karan ok").forEach { assertEquals(it, 1, finds(it, e)) }
        assertEquals("College Gang", e.title)
    }

    @Test fun `Hindi, by word and not by syllable`() {
        val e = entry("कल लाइब्रेरी चलोगे", sender = "अनुष्का शर्मा")
        assertEquals(1, finds("लाइ", e))
        assertEquals(1, finds("शर्मा कल", e))
        assertEquals("a syllable inside a word", 0, finds("ब्रे", e))
        assertEquals("after a vowel sign", 0, finds("री", e))
        assertEquals(listOf("लाइ"), marked("कल लाइब्रेरी चलोगे", "लाइ"))
        assertEquals("a conjunct stays whole", listOf("अनुष्का"), marked("अनुष्का", "अनुष्"))
    }

    @Test fun `emoji and signs are found anywhere`() {
        val e = entry("party tonight🎉 for ₹90")
        assertEquals(1, finds("🎉", e))
        assertEquals(1, finds("90", e))
        assertEquals(1, finds("₹90", e))
        assertEquals(listOf("🎉"), marked("tonight🎉!", "🎉"))
    }

    @Test fun `nothing typed finds nothing`() {
        assertEquals(0, finds("", entry("hello")))
        assertEquals(0, finds("   ", entry("hello")))
    }

    @Test fun `marks are where the words are as written`() {
        assertEquals(listOf("Lib", "lib"), marked("Library‎  lib", "lib"))
        assertEquals(listOf("ｆｉｌｅ"), marked("the ｆｉｌｅ", "file"))
    }

    @Test fun `a late find is brought into view, with who said it in front`() {
        val long = "first we went round the whole campus looking for a free room and then somebody said the seminar hall was open so we sat there"
        val hit = found(entry(long, sender = "Karan", group = "Wing"), terms("seminar"))
        assertTrue(hit.line, hit.line.startsWith("Karan: …"))
        assertTrue(hit.line, hit.line.indexOf("seminar") < 40)
        assertEquals(listOf("seminar"), hit.marks.map { hit.line.substring(it) })
        val early = found(entry("seminar\nat five"), terms("five"))
        assertEquals("seminar at five", early.line)
    }

    @Test fun `three thousand messages are searched quickly`() {
        val words = "the hall ticket PDF is on the portal now download it before the site goes down again".split(' ')
        val all = List(3000) { i -> entry(List(20) { words[(i + it * 7) % words.size] }.joinToString(" "), sender = "Person $i") }
        val asked = terms("portal down person")
        repeat(3) { search(all, asked) }
        val from = System.nanoTime()
        val hits = search(all, asked)
        val ms = (System.nanoTime() - from) / 1_000_000.0
        println("search over ${all.size} messages: $ms ms, ${hits.size} found")
        assertTrue("$ms ms", ms < 500)
    }
}
