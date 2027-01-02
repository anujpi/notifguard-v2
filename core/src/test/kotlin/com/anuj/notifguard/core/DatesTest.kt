package com.anuj.notifguard.core

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DatesTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    /** Wednesday, 10 March 2027, 2 pm. */
    private val sent = at("2027-03-10 14:00")

    private fun at(text: String) = LocalDateTime.parse(text.replace(' ', 'T')).atZone(zone).toInstant().toEpochMilli()

    private fun shown(text: String, from: Long = sent): String? = Dates.read(text, from, zone)?.date?.let {
        val time = java.time.Instant.ofEpochMilli(it.at).atZone(zone)
        DateTimeFormatter.ofPattern(if (it.allDay) "yyyy-MM-dd" else "yyyy-MM-dd HH:mm").format(time)
    }

    private fun table(cases: List<Pair<String, String?>>, from: Long = sent) {
        val wrong = cases.mapNotNull { (text, want) -> shown(text, from).let { if (it == want) null else "$text -> $it, not $want" } }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test fun `days written with the day first`() = table(
        listOf(
            "Exam on 12/3" to null, // the 3rd is within reach below
            "Exam on 15/3" to "2027-03-15",
            "test on 15/03/2027" to "2027-03-15",
            "Viva 15.03.2027" to "2027-03-15",
            "quiz on 15-03-27" to "2027-03-15",
            "Exam on 12 March" to "2027-03-12",
            "Exam on 12th March at 10 am" to "2027-03-12 10:00",
            "Submit the assignment by March 14" to "2027-03-14",
            "Assignment due 2 Apr" to "2027-04-02",
            "Fees last date 31st of March" to "2027-03-31",
            "Exam on May 12" to "2027-05-12",
            "deadline is 12th" to "2027-03-12",
            "Submit by 20th" to "2027-03-20",
            "12th ko exam hai" to "2027-03-12",
            "exam date: 18th" to "2027-03-18",
        ).drop(1),
    )

    @Test fun `days said by name`() = table(
        listOf(
            "Test tomorrow" to "2027-03-11",
            "tmrw quiz at 9am" to "2027-03-11 09:00",
            "Submission today by 5pm" to "2027-03-10 17:00",
            "Day after tomorrow viva" to "2027-03-12",
            "kal test hai" to "2027-03-11",
            "kal tak assignment submit karna hai" to "2027-03-11",
            "parso exam hai" to "2027-03-12",
            "Exam on Friday" to "2027-03-12",
            "Submit before Monday" to "2027-03-15",
            "quiz next Wednesday" to "2027-03-17",
            "presentation on fri at 2:30 pm" to "2027-03-12 14:30",
            "Deadline tonight 11:59 pm" to "2027-03-10 23:59",
            "submit assignment by 5 pm" to "2027-03-10 17:00",
            "kal 10 baje exam hai" to "2027-03-11 10:00",
            "viva tomorrow at 3" to "2027-03-11 15:00",
            "Class cancelled tomorrow" to "2027-03-11",
            "Guys, the DBMS internal test is on Friday. Bring ID cards." to "2027-03-12",
            "Fees ki last date 15/3 hai" to "2027-03-15",
            "Exam postponed from 12th to 20th" to "2027-03-20",
        ),
    )

    @Test fun `over the turn of the year`() = table(
        listOf(
            "Exam on 5 Jan" to "2027-01-05",
            "Fees due 3/1" to "2027-01-03",
            "submit by 2nd" to "2027-01-02",
            "test tomorrow" to "2027-01-01",
        ),
        at("2026-12-31 20:00"),
    )

    @Test fun `not dates`() = table(
        listOf(
            "Lunch tomorrow?",
            "See you on 15/3",
            "Happy birthday for tomorrow",
            "Exam fee is Rs 500",
            "Pay fees of ₹12/3",
            "Call 98123 45210 about the assignment",
            "I got 9/10 in the quiz",
            "scored 18/20 in the test",
            "test paper was 12/15 marks",
            "Chapters 3/4 for the test",
            "India 120/3, what a test match tomorrow",
            "Your OTP for the test is 482913, valid today",
            "Last day! Flat 50% off, offer ends tonight",
            "The exam was on Monday",
            "kal exam tha",
            "I submitted the assignment today",
            "Is there a test tomorrow?",
            "exam on 2 March",
            "exam on 10/3/2026",
            "deadline was last Friday",
            "submit by 10 am", // already past at 2 pm
            "due to rain we will meet tomorrow",
            "assignment 24/7 help",
            "12th class exam results",
            "I may 2 submit it",
            "kal exam",
            "see you at class tomorrow",
            "exam on Wednesday", // today's name: today or a week on
            "test on 31/2",
            "the quiz is at 5",
            "exam in August 2029",
            "There is a lot to say about the exam, and honestly it has been a long long week for all of us, see you Friday",
        ).map { it to null },
    )

    @Test fun `changes say what they are about`() {
        fun read(text: String) = Dates.read(text, sent, zone)?.let { it.topic to it.change }
        assertEquals("test" to DateChange.CANCELLED, read("test cancelled"))
        assertEquals("test" to DateChange.CANCELLED, read("No test tomorrow"))
        assertEquals("exam" to DateChange.POSTPONED, read("The exam has been postponed"))
        assertEquals("work" to DateChange.POSTPONED, read("deadline extended to 20th"))
        assertEquals("class" to DateChange.CANCELLED, read("class cancel ho gayi hai"))
        assertEquals("exam" to null, read("exam on 12th, not cancelled"))
        assertEquals(null, read("the match got cancelled"))
    }

    @Test fun `a message naming somebody private gives itself away`() {
        val her = Contact(name = "Priya", tier = Tier.PRIVATE)
        assertTrue(Dates.namesPrivate("ask Priya about the test", "com.whatsapp", listOf(her)))
        assertFalse(Dates.namesPrivate("ask Priyanka about the test", "com.whatsapp", listOf(her)))
        assertFalse(Dates.namesPrivate("ask Priya about the test", "com.whatsapp", listOf(her.copy(tier = Tier.PICKED))))
    }
}
