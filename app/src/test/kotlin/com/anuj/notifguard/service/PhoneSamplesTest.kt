package com.anuj.notifguard.service

import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.RawMessage
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.RawPerson
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.overlay.Banner
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Notifications in the shape, order and timing the phone's debug log showed, with every name and number made up. */
@RunWith(RobolectricTestRunner::class)
class PhoneSamplesTest {
    private val log = "com.instagram.android.igns.logging"
    private val start = 1_798_804_000_000L

    private val hers = Contact(
        name = "Roomie", tier = Tier.PRIVATE,
        handles = listOf(Handle(AppNames.INSTAGRAM, HandleType.USERNAME, "room.ie"), Handle(AppNames.WHATSAPP, HandleType.PHONE, "98765 43210")),
    )
    private val link = "content://com.android.contacts/contacts/lookup/3069r1-4F57.1782r2-4F57/437"
    private fun rig() = Rig(hers, phonesOf = { if (it == link) listOf("9876543210") else emptyList() }) { it.copy(debugLogging = true) }

    /** Instagram posts a chat's unread messages again with each new one, all chats under the same id. */
    private fun instagram(who: String, thread: String, account: String, vararg at: Long, delay: Long = 326) = RawNotification(
        key = "0|${AppNames.INSTAGRAM}|64278|direct|$thread|10352", packageName = AppNames.INSTAGRAM, id = 64278, tag = "direct|$thread",
        postTime = start + at.last() + delay, category = "msg", channelId = "ig_direct",
        groupKey = "0|${AppNames.INSTAGRAM}|g:-1-ig_direct-direct-50000000001;thread_id:$thread", template = "MessagingStyle",
        title = who, text = "m${at.last()}", conversationTitle = who, selfName = "Me", shortcutId = "direct_$thread",
        messages = at.map { RawMessage("m$it", start + it, RawPerson(who)) },
        extras = mapOf("$log.sender_id" to account, "$log.intended_recipient_id" to "50000000001"),
    )

    private fun whatsAppLine(count: Int, at: Long, person: RawPerson, chat: String) = RawNotification(
        key = "0|${AppNames.WHATSAPP}|1|null|10354", groupKey = "0|${AppNames.WHATSAPP}|1|null|10354", packageName = AppNames.WHATSAPP,
        id = 1, postTime = start + at, category = "msg", channelId = "individual_chat_defaults_21", title = "WhatsApp",
        text = "$count messages from 4 chats", people = listOf(person), shortcutId = chat,
    )

    private val times = longArrayOf(55_069, 58_057, 151_955, 303_373)

    @Test
    fun `four messages in a row on instagram each play once and all go`() {
        val rig = rig()
        for (n in 1..4) {
            assertTrue(rig.post(instagram("room.ie", "340282366841710300000000000000000000001", "60000000001", *times.copyOf(n))))
            assertEquals(n, rig.banners.size)
        }
        assertEquals(listOf("m303373", "m151955", "m58057", "m55069"), rig.box(Box.VAULT).map { it.text })
        assertTrue(rig.shade.shown.isEmpty())
        val last = rig.log().maxBy { it.id }
        assertTrue(last.reason, last.reason.startsWith("private-direct. Sent to posted: 326 ms. ") && "Its notification is gone" in last.reason)
    }

    @Test
    fun `another instagram chat under the same id is not theirs`() {
        val rig = rig()
        rig.post(instagram("room.ie", "1", "60000000001", 1))
        assertFalse(rig.post(instagram("kabir", "2", "60000000002", 2)))
        assertEquals(1, rig.banners.size)
        repeat(200) { if (rig.repository.contacts.value.single().handles.size < 3) Thread.sleep(10) }
        // And back, under a display name only the account number gives away.
        assertTrue(rig.post(instagram("Some Display Name", "1", "60000000001", 1, 90_000)))
        assertEquals(2, rig.banners.size)
    }

    @Test
    fun `whatsapp's line follows whoever wrote last`() {
        val rig = rig()
        val person = RawPerson(uri = link)
        assertTrue(rig.post(whatsAppLine(6, 0, person, "65500000000001@lid")))
        assertFalse(rig.post(whatsAppLine(7, 60_000, RawPerson("Kabir"), "65500000000002@lid")))
        assertTrue(rig.post(whatsAppLine(8, 120_000, person, "65500000000001@lid")))
        assertEquals(2, rig.banners.size)
        assertEquals(2, rig.box(Box.VAULT).size)
    }

    /** A long random day: whatever the order, reposts and locking, each private message shows once and none is left or leaks. */
    @Test
    fun `any order of messages, reposts and locking keeps the promises`() {
        repeat(25) { seed ->
            val random = Random(seed.toLong())
            val rig = rig()
            val kabir = mutableListOf<Long>()
            val theirs = mutableListOf<Long>()
            var now = 0L
            var wanted = 0
            var lines = 0
            var count = 0
            repeat(60) {
                now += 4_000 + random.nextInt(200_000)
                when (random.nextInt(8)) {
                    0, 1, 2 -> {
                        theirs += now
                        wanted++
                        assertTrue("left in the shade, seed $seed", rig.post(instagram("room.ie", "1", "60000000001", *theirs.toLongArray(), delay = random.nextInt(3_700).toLong())))
                    }
                    // Posted again unchanged.
                    3 -> if (theirs.isNotEmpty()) assertTrue(rig.post(instagram("room.ie", "1", "60000000001", *theirs.toLongArray(), delay = 3_900)))
                    // Read in the app: the next one starts afresh.
                    4 -> theirs.clear()
                    5 -> {
                        kabir += now
                        assertFalse(rig.post(instagram("kabir", "2", "60000000002", *kabir.toLongArray())))
                    }
                    6 -> {
                        count += 1 + random.nextInt(2)
                        wanted++
                        lines++
                        assertTrue(rig.post(whatsAppLine(count, now, RawPerson(uri = link), "65500000000001@lid")))
                    }
                    7 -> {
                        rig.locked = !rig.locked
                        if (!rig.locked) rig.processor.unlocked()
                    }
                }
            }
            rig.locked = false
            rig.processor.unlocked()
            val shown = rig.banners.sumOf { (it as Banner.Private).count }
            assertEquals("shown, seed $seed", wanted, shown)
            assertEquals("kept, seed $seed", wanted, rig.box(Box.VAULT).size)
            assertEquals(lines, rig.box(Box.VAULT).count { it.packageName == AppNames.WHATSAPP })
            assertTrue(rig.shade.shown.values.none { it.title == "room.ie" || it.packageName == AppNames.WHATSAPP })
            assertTrue((rig.box(Box.INBOX) + rig.box(Box.QUIET)).none { it.senderName == "room.ie" })
            assertTrue(rig.log().none { "room.ie" in it.raw.toString() || "60000000001" in it.raw.toString() })
        }
    }
}
