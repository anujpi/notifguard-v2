package com.anuj.notifguard.core

import com.anuj.notifguard.core.Samples.her
import com.anuj.notifguard.core.Samples.rahul
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordsTest {
    private val words = listOf("exam", "deadline")

    private fun hits(text: String, vararg list: String) = Words.hit(text, if (list.isEmpty()) words else list.toList())

    @Test
    fun `a word is found whole, with its plural`() {
        listOf("exam", "Exams!", "the EXAM is on", "#exam", "exam's over", "(exam)", "exam🎉", "🎉exams🎉", "deadline: Friday")
            .forEach { assertTrue(it, hits(it)) }
        listOf("example", "reexam", "exam2", "2exam", "examiner", "dead line", "").forEach { assertFalse(it, hits(it)) }
        assertTrue(hits("two classes", "class"))
    }

    @Test
    fun `a phrase is found as one`() {
        assertTrue(hits("the hall ticket is out", "hall ticket"))
        assertTrue(hits("Hall   Tickets!", "hall ticket"))
        assertFalse(hits("ticket for the hall", "hall ticket"))
        assertFalse(hits("marshall ticket", "hall ticket"))
        assertTrue(hits("c++ lab", "c++"))
    }

    @Test
    fun `Hindi words are whole too`() {
        assertTrue(hits("कल परीक्षा है", "परीक्षा"))
        assertTrue(hits("परीक्षा!", "परीक्षा"))
        // A vowel sign or another letter makes it a different word.
        assertFalse(hits("कला", "कल"))
        assertFalse(hits("अकल", "कल"))
    }

    @Test
    fun `no words, no hits`() {
        assertFalse(Words.hit("exam", emptyList()))
        assertFalse(Words.hit("exam", listOf("  ")))
        // A changed list is seen at once.
        assertTrue(Words.hit("viva", listOf("viva")))
        assertFalse(Words.hit("viva", listOf("exam")))
    }

    // The engine

    private var engine = DefaultGuardEngine()
    private val on = GuardSettings(words = words)
    private val tuck = on.copy(othersMode = OthersMode.TUCK_AWAY)

    private fun decide(
        raw: RawNotification,
        settings: GuardSettings = on,
        contacts: List<Contact> = listOf(rahul),
        replay: Boolean = false,
    ) = engine.decide(raw, contacts, settings, emptyList(), replay)

    private fun stranger(text: String = "exam moved", time: Long = 1000, name: String = "Vivek") =
        Samples.waDm(name, text, time, "919800000001@s.whatsapp.net")

    private fun check(d: Decision, reason: String, shade: Shade, alert: AlertKind, banner: Boolean, store: StoreIn) =
        assertEquals(d.reason, listOf(reason, shade, alert, banner, store), listOf(d.reason, d.shade, d.alert, d.showBanner, d.storeIn))

    private fun pinged(d: Decision) = check(d, "word", Shade.KEEP, AlertKind.DEFAULT, true, StoreIn.INBOX)
    private fun kept(d: Decision, store: StoreIn = StoreIn.INBOX) = check(d, "word", Shade.KEEP, AlertKind.NONE, false, store)

    /** With no hit, a notification is decided as if there were no words at all. */
    private fun asBefore(raw: RawNotification, settings: GuardSettings = on, contacts: List<Contact> = listOf(rahul)) {
        val with = DefaultGuardEngine().decide(raw, contacts, settings)
        val without = DefaultGuardEngine().decide(raw, contacts, settings.copy(words = emptyList()))
        assertEquals(without, with)
    }

    @Test
    fun `a stranger's message with a word gets through`() {
        val d = decide(stranger())
        pinged(d)
        assertNull(d.contact)
        assertEquals("exam moved", d.hit!!.text)
        assertEquals("person", Expect.of(d).presentation)
    }

    @Test
    fun `without a hit nothing changes`() {
        asBefore(stranger("see you"))
        asBefore(stranger("for example"), tuck)
        asBefore(Samples.waGroup(group = "Trek", sender = "Vivek", text = "hi"), tuck)
        asBefore(Samples.waGroup(group = "Trek", text = "hi"))
        asBefore(Samples.waDm())
        asBefore(Samples.app("in.swiggy.android", "exam", "exam offer"), tuck)
    }

    @Test
    fun `the banner says the newest message with a word`() {
        val raw = stranger().copy(
            messages = listOf(Samples.msg("Vivek", "exam today", 1000), Samples.msg("Vivek", "deadline too", 1001), Samples.msg("Vivek", "ok", 1002)),
        )
        val d = decide(raw)
        pinged(d)
        assertEquals("deadline too", d.hit!!.text)
        assertEquals(3, d.newMessages.size)
    }

    @Test
    fun `a silent group is no silence for a word`() {
        val d = decide(Samples.waGroup(group = "Trek", sender = "Vivek", text = "Exams from Monday"), tuck)
        pinged(d)
        assertEquals("group", Expect.of(d).presentation)
    }

    @Test
    fun `a group's or sender's name is not a message`() {
        asBefore(Samples.waGroup(group = "Exam Cell", sender = "Vivek", text = "hi"))
        asBefore(stranger("hi", name = "Deadline"))
    }

    @Test
    fun `an app that may sound is a word too`() {
        pinged(decide(stranger(), on.copy(allowedPackages = setOf(AppNames.WHATSAPP))))
    }

    @Test
    fun `a picked person's other group pings with their sound, every time`() {
        val d = decide(Samples.waGroup(group = "Trek", text = "exam tomorrow"))
        check(d, "picked-in-group", Shade.KEEP, AlertKind.PICKED, true, StoreIn.INBOX)
        assertEquals(rahul, d.contact)
        assertEquals("exam tomorrow", d.hit!!.text)
        // Somebody is picked there, so there is no limit.
        check(decide(Samples.waGroup(group = "Trek", text = "deadline", time = 9000)), "picked-in-group", Shade.KEEP, AlertKind.PICKED, true, StoreIn.INBOX)
    }

    @Test
    fun `banner settings only change the banner`() {
        check(decide(stranger(), on.copy(bannersOn = false)), "word", Shade.KEEP, AlertKind.DEFAULT, false, StoreIn.INBOX)
        engine = DefaultGuardEngine()
        check(decide(stranger(), on.copy(skipBannerWhenAppPopsUp = true)), "word", Shade.KEEP, AlertKind.DEFAULT, false, StoreIn.INBOX)
    }

    @Test
    fun `replay stores without a sound, and does not start the five minutes`() {
        kept(decide(stranger(), replay = true))
        pinged(decide(stranger("exam again", 20_000)))
    }

    @Test
    fun `with the guard off words do nothing`() {
        asBefore(stranger(), on.copy(guardOn = false))
        asBefore(Samples.waGroup(group = "Trek", text = "exam"), on.copy(guardOn = false))
    }

    @Test
    fun `a repost stays in the shade with nothing new`() {
        pinged(decide(stranger(), tuck))
        val again = decide(stranger(), tuck)
        kept(again, StoreIn.NONE)
        assertEquals(emptyList<ParsedMessage>(), again.newMessages)
    }

    @Test
    fun `what follows in the same unread chat is as quiet, or as loud, as it ever was`() {
        val first = Samples.waGroup(group = "Trek", sender = "Vivek", text = "exam on Monday")
        val more = first.copy(postTime = 400_000, messages = first.messages + RawMessage("who has a pen", 400_000, RawPerson("Vivek")))
        decide(first)
        kept(decide(more), StoreIn.QUIET)
        engine = DefaultGuardEngine()
        val sounds = on.copy(allowedPackages = setOf(AppNames.WHATSAPP))
        decide(first, sounds)
        val d = decide(more, sounds)
        assertEquals(AlertKind.DEFAULT, d.alert)
        assertFalse(d.showBanner)
    }

    @Test
    fun `one ping per chat in five minutes`() {
        val minute = 60_000L
        pinged(decide(stranger(time = 1000)))
        kept(decide(stranger("exam?", 1000 + 2 * minute)))
        kept(decide(stranger("exam!", 1000 + 4 * minute)))
        // Another chat has its own five minutes.
        pinged(decide(Samples.waGroup(group = "Trek", sender = "Vivek", text = "exam", time = 1000 + 4 * minute)))
        pinged(decide(stranger("exam now", 1000 + 5 * minute)))
        kept(decide(stranger("exam then", 1000 + 7 * minute)))
    }

    @Test
    fun `missed calls and summaries never count`() {
        val all = on.copy(words = listOf("missed", "call", "exam", "messages"))
        asBefore(Samples.waCall("Vivek", missed = true), all)
        asBefore(Samples.waSummary("Vivek: exam", "Trek: exam"), all)
        asBefore(stranger().copy(isGroupSummary = true), all)
        asBefore(Samples.waCall("Exam"), all)
    }

    @Test
    fun `mail with a word in its subject gets through, once`() {
        for (category in listOf("email", null)) {
            engine = DefaultGuardEngine()
            val mail = Samples.app(AppNames.GMAIL, "College Office", "Exam form", category)
            val d = decide(mail)
            pinged(d)
            assertEquals("Exam form", d.hit!!.text)
            assertEquals(1, d.newMessages.size)
            kept(decide(mail), StoreIn.NONE)
        }
    }

    @Test
    fun `a word in the sender's line of a mail counts, and mail without one is as before`() {
        pinged(decide(Samples.app(AppNames.GMAIL, "Exam Cell", "Read this", null)))
        asBefore(Samples.app(AppNames.GMAIL, "Aman", "Notes", "email"), tuck)
        asBefore(Samples.app(AppNames.GMAIL, "Aman", "Notes", null), tuck)
        // Moved to the Quiet box, a mail without a word still goes there whole.
        val moved = on.with(AppNames.GMAIL, AppWay.QUIET)
        val d = decide(Samples.app(AppNames.GMAIL, "Aman", "Notes", null), moved)
        check(d, "tucked", Shade.CANCEL, AlertKind.NONE, false, StoreIn.QUIET)
        assertEquals(1, d.newMessages.size)
    }

    @Test
    fun `somebody he switched off stays off`() {
        val off = rahul.copy(enabled = false)
        asBefore(Samples.waDm(text = "exam"), contacts = listOf(off))
        asBefore(Samples.waDm(text = "exam"), contacts = listOf(off.copy(backAt = 10_000_000)))
    }

    @Test
    fun `nothing from a private person counts, switched on or off`() {
        for (private in listOf(her, her.copy(enabled = false), her.copy(enabled = false, includeGroups = false))) {
            val contacts = listOf(rahul, private)
            val dm = Samples.waDm(her.name, "exam", jid = "919800000002@s.whatsapp.net")
            if (private.enabled) assertEquals("private-direct", decide(dm, contacts = contacts).reason)
            else asBefore(dm, contacts = contacts)
            val group = Samples.waGroup(group = "Trek", sender = her.name, text = "exam")
            val d = DefaultGuardEngine().decide(group, contacts, on)
            assertTrue(d.reason, d.reason != "word" && d.hit == null)
        }
    }

    @Test
    fun `a private message in a group silences only itself`() {
        fun group(vararg messages: RawMessage) = Samples.waGroup(group = "Trek", sender = "Vivek", text = "exam").copy(messages = messages.toList())
        for (private in listOf(her.copy(enabled = false, includeGroups = false), her.copy(includeGroups = false))) {
            engine = DefaultGuardEngine()
            val d = decide(group(Samples.msg(her.name, "hello", 1000), Samples.msg("Vivek", "exam", 2000)), contacts = listOf(private))
            pinged(d)
            // What she wrote isn't put in the Inbox along with it.
            assertEquals(listOf("exam"), d.newMessages.map { it.text })
            asBefore(group(Samples.msg(her.name, "exam", 1000), Samples.msg("Vivek", "hello", 2000)), contacts = listOf(private))
        }
    }

    @Test
    fun `a private person's line after a word is kept as it would have been`() {
        val private = her.copy(includeGroups = false)
        val first = Samples.waGroup(group = "Trek", sender = "Vivek", text = "exam").copy(messages = listOf(Samples.msg("Vivek", "exam", 1000)))
        decide(first, contacts = listOf(private))
        val d = decide(first.copy(postTime = 9000, messages = first.messages + Samples.msg(her.name, "ok", 9000)), contacts = listOf(private))
        kept(d, StoreIn.QUIET)
        assertEquals(listOf("ok"), d.newMessages.map { it.text })
    }

    @Test
    fun `a picked person's word in a group isn't shown if it names somebody private`() {
        val d = decide(Samples.waGroup(group = "Trek", text = "exam with ${her.name}"), contacts = listOf(rahul, her.copy(includeGroups = false)))
        check(d, "picked-in-group", Shade.KEEP, AlertKind.PICKED, false, StoreIn.INBOX)
    }

    @Test
    fun `whoever he switched off doesn't ping through a group either`() {
        val off = rahul.copy(enabled = false, includeGroups = false)
        for (contact in listOf(off, off.copy(backAt = 10_000_000))) {
            asBefore(Samples.waGroup(group = "Trek", sender = rahul.name, text = "exam"), contacts = listOf(contact))
            engine = DefaultGuardEngine()
            pinged(decide(Samples.waGroup(group = "Trek", sender = "Vivek", text = "exam"), contacts = listOf(contact)))
        }
    }

    @Test
    fun `a stranger who names somebody private is heard, but not shown`() {
        for (private in listOf(her, her.copy(enabled = false, includeGroups = false))) {
            engine = DefaultGuardEngine()
            check(decide(stranger("exam with ${her.name}"), contacts = listOf(private)), "word", Shade.KEEP, AlertKind.DEFAULT, false, StoreIn.INBOX)
        }
    }

    @Test
    fun `a word deep in a mail is not enough`() =
        asBefore(Samples.app(AppNames.GMAIL, "Shop", "Big sale", null).copy(bigText = "Big sale\nHi, no exam today"))

    @Test
    fun `a switched off private person's mail says nothing`() {
        val off = her.copy(enabled = false)
        asBefore(Samples.app(AppNames.GMAIL, her.name, "exam", null), contacts = listOf(off))
        asBefore(Samples.app("com.microsoft.office.outlook", her.name, "exam", "email"), contacts = listOf(off))
    }

    @Test
    fun `an export holds no words`() {
        val raw = stranger()
        val told = Pseudonyms(::testHash).sample(raw, emptyList(), on, false, emptyList(), Expect.of(decide(raw)), "word")
        assertEquals(emptyList<String>(), told.cases.single().settings.words)
    }
}
