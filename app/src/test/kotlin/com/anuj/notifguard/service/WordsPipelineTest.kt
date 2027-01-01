package com.anuj.notifguard.service

import com.anuj.notifguard.COLLEGE
import com.anuj.notifguard.Fake
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.overlay.BannerQueue
import com.anuj.notifguard.ui.screens.testExport
import com.anuj.notifguard.ui.theme.WhiteCord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** One of his words, from the notification to the banner and the Inbox. */
@RunWith(RobolectricTestRunner::class)
class WordsPipelineTest {
    private fun rig(vararg contacts: Contact = arrayOf(PRIYA, RAHUL, COLLEGE)) =
        Rig(*contacts) { it.copy(words = listOf("exam"), othersMode = OthersMode.TUCK_AWAY) }

    @Test
    fun `a stranger's word gets a banner, a sound and an Inbox row`() {
        val rig = rig()
        assertFalse(rig.post(Fake.dm("Vivek", "the exam moved")))
        val banner = rig.banners.single() as Banner.Person
        assertEquals("Vivek", banner.contact.name)
        assertEquals("the exam moved", banner.text)
        assertTrue(banner.contact.id < 0)
        assertTrue(banner.cord === WhiteCord)
        assertEquals(listOf("default"), rig.pinged)
        val stored = rig.box(Box.INBOX).single()
        assertNull(stored.contactId)
        assertEquals("Vivek", stored.senderName)
        assertTrue(rig.box(Box.QUIET).isEmpty())
        // The tap still finds the notification.
        banner.onOpen()
        assertEquals(listOf(stored.notificationKey), rig.opened)
        assertEquals(listOf<String?>(null), rig.links)
        // Nobody is made up in his people.
        assertEquals(3, rig.repository.contacts.value.size)
    }

    @Test
    fun `a silent group says who wrote the word`() {
        val rig = rig()
        rig.post(Fake.whatsAppGroup("Hostel B Wing", "Vivek", "exam at 9"))
        val banner = rig.banners.single() as Banner.Group
        assertEquals("Hostel B Wing", banner.groupName)
        assertEquals("Vivek", banner.senderName)
        assertEquals("exam at 9", banner.text)
        assertEquals("Hostel B Wing", rig.box(Box.INBOX).single().groupName)
    }

    @Test
    fun `two chats never take each other's banner`() {
        val rig = rig()
        rig.post(Fake.dm("Vivek", "exam?"))
        rig.post(Fake.dm("Nikhil", "exam!"))
        val (first, second) = rig.banners
        assertTrue(first.contact.id != second.contact.id)
        val queue = BannerQueue()
        rig.banners.forEach(queue::offer)
        assertEquals(1, queue.waitingCount)
    }

    @Test
    fun `mail with a word gets through`() {
        val rig = rig()
        rig.post(Fake.plain(AppNames.GMAIL, "Exam Cell", "Hall tickets are out", category = "email"))
        assertEquals("Exam Cell", rig.banners.single().contact.name)
        assertEquals(1, rig.box(Box.INBOX).size)
    }

    @Test
    fun `nothing of a private person's reaches a banner, on or off`() {
        for (private in listOf(PRIYA, PRIYA.copy(enabled = false))) {
            val rig = rig(private, RAHUL)
            rig.post(Fake.dm("Priya", "exam tonight"))
            rig.post(Fake.whatsAppGroup("Hostel B Wing", "Priya", "exam at 9"))
            assertTrue(rig.banners.none { it !is Banner.Private })
            assertFalse("default" in rig.pinged)
            assertTrue(rig.box(Box.INBOX).isEmpty())
        }
    }

    @Test
    fun `a private person switched off is still known by a looked up number`() {
        val link = "content://com.android.contacts/contacts/lookup/1/2"
        val rig = Rig(PRIYA.copy(enabled = false), phonesOf = { listOf("9876543210") }) { it.copy(words = listOf("exam")) }
        rig.post(Fake.whatsApp("Zed", Fake.Line("Zed", "exam", 5000, uri = link)))
        assertTrue(rig.banners.isEmpty())
        assertTrue(rig.box(Box.INBOX).isEmpty())
    }

    @Test
    fun `an export says nothing of his words`() {
        val rig = Rig(RAHUL) { it.copy(words = listOf("marmalade"), debugLogging = true) }
        rig.post(Fake.dm("Vivek", "marmalade"))
        val entry = rig.log().single()
        assertTrue(entry.reason.startsWith("word"))
        assertEquals(emptyList<String>(), entry.sample!!.cases.single().settings.words)
        assertFalse(testExport(rig.log()).contains("marmalade", ignoreCase = true))
    }
}
