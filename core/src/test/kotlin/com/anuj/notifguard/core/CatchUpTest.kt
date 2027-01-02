package com.anuj.notifguard.core

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatchUpTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    /** 4 January 2027 is a Monday. */
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime.of(2027, 1, 3 + day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun week(mode: ModeId, from: Int, to: Int, vararg days: Int) =
        GuardSettings().withRules(mode, ModeRules(slots = listOf(Slot(days.toSet(), from * 60, to * 60))))

    private fun GuardSettings.ended(day: Int, hour: Int, minute: Int = 0) = modeEnded(at(day, hour, minute), zone)

    @Test fun `one started by hand has ended once its time is up, for twelve hours`() {
        val exam = GuardSettings().startFor(ModeId.EXAM, 60, at(1, 10))
        assertNull(exam.ended(1, 10, 30))
        val over = ModeNow(ModeId.EXAM, at(1, 10), at(1, 11))
        assertEquals(over, exam.ended(1, 11))
        assertEquals(over, exam.ended(1, 23))
        assertNull(exam.ended(1, 23, 1))
        assertNull(GuardSettings().ended(1, 11))
    }

    @Test fun `ended early it ran from its start to when he ended it`() {
        val exam = GuardSettings().startFor(ModeId.EXAM, 120, at(1, 10)).endMode(at(1, 10, 20), zone)
        assertEquals(ModeNow(ModeId.EXAM, at(1, 10), at(1, 10, 20)), exam.ended(1, 10, 30))
        // Pressing End again with nothing on forgets nothing.
        assertEquals(exam.endedRun, exam.endMode(at(1, 10, 40), zone).endedRun)
    }

    @Test fun `a time of the week ends by itself, early, or over midnight`() {
        val day = week(ModeId.LECTURE, 9, 11, 1)
        assertNull(day.ended(1, 10))
        assertEquals(ModeNow(ModeId.LECTURE, at(1, 9), at(1, 11)), day.ended(1, 11, 30))
        assertEquals(ModeNow(ModeId.LECTURE, at(1, 9), at(1, 9, 45)), day.endMode(at(1, 9, 45), zone).ended(1, 10))
        val night = week(ModeId.SLEEP, 23, 7, 7)
        assertEquals(ModeNow(ModeId.SLEEP, at(0, 23), at(1, 7)), night.ended(1, 8))
        assertNull(night.ended(1, 19, 1))
    }

    @Test fun `a long one that began two days back is still found`() {
        val long = GuardSettings().withRules(ModeId.SLEEP, ModeRules(slots = listOf(Slot(setOf(1), 13 * 60, 12 * 60))))
        assertEquals(ModeNow(ModeId.SLEEP, at(1, 13), at(2, 12)), long.ended(2, 23, 30))
    }

    @Test fun `the one that ended last is the one, and none while one is on`() {
        val lectures = week(ModeId.LECTURE, 9, 11, 1)
        assertEquals(ModeId.LECTURE, lectures.ended(1, 12)?.mode)
        val day = lectures.startFor(ModeId.EXAM, 60, at(1, 13))
        assertNull(day.ended(1, 13, 30))
        assertEquals(ModeId.EXAM, day.ended(1, 15)?.mode)
        // Ending one started by hand during a time of the week ends both, and covers both.
        val both = week(ModeId.LECTURE, 9, 11, 1).startFor(ModeId.EXAM, 120, at(1, 10)).endMode(at(1, 10, 30), zone)
        assertEquals(ModeNow(ModeId.EXAM, at(1, 9), at(1, 10, 30)), both.ended(1, 10, 45))
    }

    @Test fun `with the clock put back nothing has ended that is still to come`() {
        val exam = GuardSettings().startFor(ModeId.EXAM, 60, at(3, 10))
        assertNull(exam.ended(1, 10))
        assertNull(exam.endMode(at(3, 10, 30), zone).ended(1, 10))
    }

    private fun held(chat: String, text: String, minute: Int = 0, who: String? = null, quotable: Boolean = true) =
        Held(chat, chat, who, text, at(1, 10, minute), quotable)

    private fun order(vararg held: Held) = CatchUp.chats(held.toList(), zone).map { it.title }

    @Test fun `a question, a date and being asked for come before chatter`() {
        val chatter = List(20) { held("Wing", "lol ok $it", it, "Vivek") }
        val all = chatter + held("Asha", "are you coming tonight") + held("Ravi", "the fees deadline is 12/1") +
            held("Neel", "call me") + held("Mum", "reached home", 5)
        assertEquals(listOf("Neel", "Asha", "Ravi", "Wing", "Mum"), order(*all.toTypedArray()))
    }

    @Test fun `a group cannot push out a question put to him`() {
        val group = List(30) { held("Wing", "who has the charger? $it", it % 50, "Vivek") }
        assertEquals(listOf("Asha", "Wing"), order(*(group + held("Asha", "did you submit it?")).toTypedArray()))
    }

    @Test fun `Hinglish asks too, and several tries in a row`() {
        for (text in listOf("kaha hai", "kidhar ho", "kab aayega", "bhai sun", "urgent", "where r u", "Call me back")) {
            assertEquals(text, listOf("A", "B"), order(held("B", "ok then", 30), held("A", text)))
        }
        val tries = listOf(held("A", "hey", 0), held("A", "hello", 2), held("A", "there?", 4))
        assertEquals(listOf("A", "B"), order(*(tries + held("B", "what time is it")).toTypedArray()))
        assertEquals(listOf("B", "A"), order(held("A", "hey", 0), held("A", "hello", 30), held("B", "free?", 1)))
    }

    @Test fun `a question needs no mark, and an order is not one`() {
        for (text in listOf("did you eat", "are we meeting", "ok, can you send it", "what time")) {
            assertEquals(text, listOf("A", "B"), order(held("B", "ok", 30), held("A", text)))
        }
        for (text in listOf("have a good day", "do one thing", "the one who called")) {
            assertEquals(text, listOf("B", "A"), order(held("B", "ok", 30), held("A", text)))
        }
    }

    @Test fun `with nothing to tell them apart, the most and then the newest`() {
        assertEquals(listOf("Two", "Late", "Early"), order(held("Early", "a", 1), held("Late", "b", 9), held("Two", "c", 2), held("Two", "d", 3)))
    }

    @Test fun `the line quotes the most telling message, not the last`() {
        val line = CatchUp.chats(listOf(held("A", "where are you", 1), held("A", "ok", 9)), zone).single()
        assertEquals("where are you", line.snippet)
        assertEquals(2, line.count)
        assertEquals(at(1, 10, 9), line.newest)
        assertEquals("Vivek: ok", CatchUp.chats(listOf(held("W", "ok", 1, "Vivek")), zone).single().snippet)
        assertEquals("newer", CatchUp.chats(listOf(held("A", "older", 1), held("A", "newer", 2)), zone).single().snippet)
    }

    @Test fun `a long one is cut between words, around what tells`() {
        val long = "the hall ticket PDF is on the portal now and you should download it before the site goes down again"
        val start = CatchUp.chats(listOf(held("A", long)), zone).single().snippet!!
        assertTrue(start, start.endsWith("…") && start.length <= 65 && long.startsWith(start.dropLast(1)))
        assertTrue(long[start.length - 1] == ' ')
        val late = CatchUp.chats(listOf(held("A", "$long, call me when you can")), zone).single().snippet!!
        assertTrue(late, late.startsWith("…") && "call me when you can" in late)
        assertEquals("two lines here", CatchUp.chats(listOf(held("A", "two lines\nhere")), zone).single().snippet)
    }

    @Test fun `sales and addresses ask nothing`() {
        assertEquals(listOf("A", "Shop"), order(held("Shop", "Why wait? Flat 50% off", 30), held("A", "coming?")))
        assertEquals(listOf("B", "Link"), order(held("Link", "https://x.com/a?b=1"), held("B", "ok", 30)))
    }

    @Test fun `words that may not be repeated are counted and never quoted`() {
        val line = CatchUp.chats(listOf(held("A", "fine", 1), held("A", "where is she?", 2, quotable = false)), zone).single()
        assertEquals(2, line.count)
        assertEquals("fine", line.snippet)
        assertNull(CatchUp.chats(listOf(held("A", "x", quotable = false)), zone).single().snippet)
    }

    @Test fun `somebody private is heard of by name or number, in any app`() {
        val names = PrivateNames(listOf(Contact(1, "Priya", tier = Tier.PRIVATE), Contact(2, "Rahul")))
        assertTrue(names.says("ask priya about it", AppNames.WHATSAPP))
        assertFalse(names.says("ask rahul about it", AppNames.WHATSAPP))
        assertFalse(names.says("priyanka", AppNames.WHATSAPP))
    }
}
