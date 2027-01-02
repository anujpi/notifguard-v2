package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What any app can send: nothing of it may hold the phone up. */
class HostileTextTest {
    private val size = 500_000

    private fun long(part: String) = part.repeat(size / part.length + 1).take(size)

    private val hostile = listOf(
        "a" + long(" ") + "b",
        long("1"),
        long("1 "),
        long("1234 "),
        long("12/3 "),
        "otp Rs" + long(" ") + "x 1234",
        "exam on" + long(" ") + "x " + "3/4 ".repeat(2_000),
        "exam " + long("12/3 "),
        "from " + long(".") + "x",
        "x" + long(" (") + "y",
        long("( 1 "),
        long(".,·- "),
        long("\u0001\u0002\u007f"),
        long("a\u0301\u0323"),
        long("missed 1 "),
    )

    private fun timed(name: String, work: () -> Unit) {
        val from = System.nanoTime()
        work()
        val millis = (System.nanoTime() - from) / 1_000_000
        assertTrue("$name took $millis ms", millis < 900)
    }

    @Test
    fun `hostile titles and texts are read in well under a second`() {
        val parser = DefaultNotificationParser()
        val matcher = DefaultIdentityMatcher()
        hostile.forEachIndexed { i, s ->
            val raws = listOf(
                Samples.waDm(name = s, jid = null),
                Samples.waPlain(s, s),
                Samples.igDm(s, s),
                Samples.missedCall(s, s).copy(textLines = listOf(s)),
            )
            timed("parse and match $i") { raws.forEach { matcher.match(parser.parse(it), Samples.everyone) } }
            timed("code $i") { OneTimeCode.isIn(s) }
            timed("date $i") { Dates.read(s, 0) }
            timed("names $i") { Dates.namesPrivate(s, Samples.WA, listOf(Samples.her)) }
            timed("display $i") { TextCleaner.display(s) }
        }
    }

    @Test
    fun `ordinary texts read as before`() {
        assertEquals("Priya", TextCleaner.display("Priya   (2 new messages)"))
        assertEquals("Gang: Rahul", TextCleaner.display("Gang (3 messages): Rahul"))
        assertTrue(OneTimeCode.isIn("Your OTP is 482913. Do not share it."))
        assertTrue(!OneTimeCode.isIn("Paid Rs     4829 for order 5510"))
    }

    @Test
    fun `clipping keeps new lines and tabs, drops other control characters and half a character`() {
        assertEquals("a\nb\tc", TextCleaner.clip("a\nb\tc\r\u0000\u007f", 100))
        assertEquals("ab", TextCleaner.clip("ab\uD83D\uDE00", 3))
    }
}
