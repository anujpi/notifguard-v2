package com.anuj.notifguard.service

import android.app.Notification
import android.app.Person
import android.content.Context
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.Fake
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Dates
import com.anuj.notifguard.core.DefaultNotificationParser
import com.anuj.notifguard.core.OneTimeCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HostileNotificationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun huge(part: String) = part.repeat(500_000 / part.length)

    @Test
    fun `what is copied is cut short, the newest messages kept`() {
        val long = huge("x")
        val note = Notification.Builder(context, "c").build()
        note.extras.putCharSequence(Notification.EXTRA_CONVERSATION_TITLE, long)
        // Set by hand: the system's own style keeps only a few.
        note.extras.putParcelableArray(
            Notification.EXTRA_MESSAGES,
            Array(300) {
                Bundle().apply {
                    putCharSequence("text", "${it + 1} $long".take(6_000))
                    putLong("time", it + 1L)
                    putParcelable("sender_person", Person.Builder().setName("A$long".take(600)).build())
                }
            },
        )
        note.extras.putCharSequence(Notification.EXTRA_TITLE, long)
        note.extras.putCharSequence(Notification.EXTRA_TEXT, "a\u0000b\r\n\tc$long")
        note.extras.putCharSequenceArray(Notification.EXTRA_TEXT_LINES, Array(200) { long.take(900) })
        note.extras.putParcelableArrayList(Notification.EXTRA_PEOPLE_LIST, ArrayList(List(300) { Person.Builder().setName("P$it").setKey(long.take(900)).build() }))
        repeat(120) { note.extras.putString("k$it", long.take(900)) }
        note.extras.putBundle("nest", Bundle().apply { repeat(100) { putString("$it", long.take(900)) } })
        val raw = RawExtractor.extract(Fake.sbn(AppNames.TELEGRAM, note))

        assertEquals(500, raw.title!!.length)
        assertEquals(500, raw.conversationTitle!!.length)
        assertTrue(raw.text!!.startsWith("ab\n\tc") && raw.text!!.length <= 5_000)
        assertEquals(50, raw.textLines.size)
        assertTrue(raw.textLines.all { it.length == 500 })
        assertEquals(100, raw.messages.size)
        assertEquals(300L, raw.messages.last().time)
        assertTrue(raw.messages.all { it.sender!!.name!!.length == 500 })
        // All of them together hold no more than eight such long ones.
        assertEquals(List(92) { null } + List(8) { 5_000 }, raw.messages.map { it.text?.length })
        assertTrue(raw.cut)
        assertEquals(100, raw.people.size)
        assertTrue(raw.people.all { it.key!!.length == 500 })
        assertTrue(raw.extras.size <= 50 && raw.extras.values.all { it.length <= 500 })
    }

    @Test
    fun `hostile notifications are read in well under a second`() {
        val hostile = listOf("a" + huge(" ") + "b", huge("1234 "), huge("12/3 "), "exam on" + huge(" ") + "x 1234 3/4", huge("\u0001 "))
        hostile.forEachIndexed { i, s ->
            val note = Notification.Builder(context, "c").setContentTitle(s).setContentText(s).setCategory("msg").build()
            note.extras.putCharSequence(Notification.EXTRA_BIG_TEXT, s)
            val sbn = Fake.sbn(AppNames.WHATSAPP, note)
            val from = System.nanoTime()
            val raw = RawExtractor.extract(sbn)
            DefaultNotificationParser().parse(raw)
            OneTimeCode.isIn(raw.bigText.orEmpty())
            Dates.read(raw.bigText.orEmpty(), 0)
            val millis = (System.nanoTime() - from) / 1_000_000
            assertTrue("$i took $millis ms", millis < 900)
        }
    }
}
