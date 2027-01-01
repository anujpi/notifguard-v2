package com.anuj.notifguard.service

import android.app.Notification
import android.app.Person
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Parcel
import android.os.Parcelable
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.Fake
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.RawJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RawExtractorTest {

    private class Odd : Parcelable {
        override fun describeContents() = 0
        override fun writeToParcel(dest: Parcel, flags: Int) = dest.writeInt(1)
    }

    @Test
    fun `messaging style keeps senders and marks the owner's own messages`() {
        val raw = RawExtractor.extract(
            Fake.whatsApp(
                "Rahul",
                Fake.Line("Rahul", "hi", 10, key = "k1", uri = "tel:+919812345678"),
                Fake.Line(null, "hello", 20),
                jid = "123456789012345@lid",
            ),
        )
        assertEquals("MessagingStyle", raw.template)
        assertEquals("You", raw.selfName)
        assertEquals("Rahul", raw.messages[0].sender?.name)
        assertEquals("k1", raw.messages[0].sender?.key)
        assertEquals("tel:+919812345678", raw.messages[0].sender?.uri)
        assertNull(raw.messages[1].sender)
        assertEquals("123456789012345@lid", raw.shortcutId)
        assertEquals("msg", raw.category)
    }

    @Test
    fun `the ranked conversation shortcut fills in only a missing id`() {
        val bare = Fake.instagram("a", "b")
        assertEquals("ranked", RawExtractor.extract(bare, rankedShortcutId = "ranked").shortcutId)
        val own = Fake.telegram("A", "b")
        assertTrue(RawExtractor.extract(own, rankedShortcutId = "ranked").shortcutId!!.startsWith("ndid_"))
    }

    @Test
    fun `platform style with historic and legacy senders`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val me = Person.Builder().setName("Me").build()
        @Suppress("DEPRECATION")
        val legacy = Notification.MessagingStyle.Message("new", 2, "B")
        val style = Notification.MessagingStyle(me)
            .setConversationTitle("Trip")
            .setGroupConversation(true)
            .addHistoricMessage(Notification.MessagingStyle.Message("old", 1, Person.Builder().setName("A").build()))
            .addMessage(Notification.MessagingStyle.Message("from me", 3, me))
            .addMessage(legacy)
        val raw = RawExtractor.extract(
            Fake.sbn(AppNames.TELEGRAM, Notification.Builder(context, "c").setStyle(style).build()),
        )
        assertEquals(listOf("old", "from me", "new"), raw.messages.map { it.text })
        assertEquals(listOf("A", null, "B"), raw.messages.map { it.sender?.name })
        assertTrue(raw.isGroupConversation)
        assertEquals("Trip", raw.conversationTitle)
    }

    @Test
    fun `flags and inbox lines`() {
        val summary = RawExtractor.extract(Fake.whatsAppSummary("A: 1", "B: 2"), importance = 4)
        assertTrue(summary.isGroupSummary)
        assertEquals(listOf("A: 1", "B: 2"), summary.textLines)
        assertEquals("InboxStyle", summary.template)
        assertEquals(4, summary.importance)
        assertTrue(RawExtractor.extract(Fake.ringing("A")).isOngoing)
        assertFalse(RawExtractor.extract(Fake.ringing("A")).isClearable)
    }

    @Test
    fun `strange extras never throw and pictures are left out`() {
        val sbn = Fake.plain("com.weird", "t", "x")
        sbn.notification.extras.apply {
            putParcelable("odd", Odd())
            putParcelable("picture", Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))
            putParcelableArray(Notification.EXTRA_MESSAGES, arrayOf<Parcelable>(Odd(), Bundle()))
            putString(Notification.EXTRA_PEOPLE_LIST, "not a list")
            putInt(Notification.EXTRA_TITLE, 5)
            putString("long", "y".repeat(2000))
            putBundle("nested", Bundle().apply { putString("a", "b") })
        }
        val raw = RawExtractor.extract(sbn)
        assertEquals("x", raw.text)
        assertNull(raw.title)
        assertFalse("picture" in raw.extras)
        assertEquals("<Odd>", raw.extras["odd"])
        assertEquals("{a=b}", raw.extras["nested"])
        assertEquals(500, raw.extras.getValue("long").length)
        assertEquals(raw, RawJson.decode(RawJson.encode(raw)))
    }
}
