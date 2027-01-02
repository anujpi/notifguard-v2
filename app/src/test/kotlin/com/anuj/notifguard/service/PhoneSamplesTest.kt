package com.anuj.notifguard.service

import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.DefaultGuardEngine
import com.anuj.notifguard.core.Expect
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.RawMessage
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.RawPerson
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.RawJson
import com.anuj.notifguard.ui.discreet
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
        assertTrue("which private person, by number only", Regex("\\. Private person \\d+\\.").containsMatchIn(last.reason))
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

    private class Who(
        val contact: Contact?, val waName: String, val igName: String?, val account: String, val jid: String, val uri: String? = null,
    ) {
        val hidden get() = contact?.tier == Tier.PRIVATE
    }

    private val noorLink = "content://com.android.contacts/contacts/lookup/77r1-AB/12"

    private fun everyone() = listOf(
        // Known on WhatsApp only by the number behind a contact link, whatever name the phone has saved.
        Who(hers, "Asha 2nd floor", "room.ie", "60000000001", "65500000000001@lid", link),
        Who(
            Contact(
                name = "Noor", tier = Tier.PRIVATE, includeGroups = true,
                handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Noor ❤️"), Handle(AppNames.INSTAGRAM, HandleType.USERNAME, "noor.k")),
            ),
            "Noor ❤️", "noor.k", "60000000002", "919000022222@s.whatsapp.net",
        ),
        Who(Contact(name = "Kabir", handles = listOf(Handle(null, HandleType.NAME, "Kabir"))), "Kabir", "Kabir", "60000000003", "919000033333@s.whatsapp.net"),
        Who(Contact(name = "Meera", includeGroups = true, handles = listOf(Handle(AppNames.INSTAGRAM, HandleType.USERNAME, "meera.s"))), "Meera S", "meera.s", "60000000004", "919000044444@s.whatsapp.net"),
        Who(null, "Dev", "dev_d", "60000000005", "919000055555@s.whatsapp.net"),
        Who(null, "+91 70000 66666", "zoya.z", "60000000006", "917000066666@s.whatsapp.net", noorLink),
    )

    private val flat = Contact(name = "Flat 12", kind = ContactKind.GROUP, handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Flat 12")))

    private val filler = listOf("", "", "", " " + "long ".repeat(3_000), " שלום, מה קורה? \u200F", " \u202Eمرحبا\u202C 🌴", " Missed voice call", " This message was deleted")

    /** [odd] says which field an app left out this time. */
    private fun chat(app: String, who: Who, group: String?, history: List<RawMessage>, at: Long, odd: Int): RawNotification {
        val whatsApp = app == AppNames.WHATSAPP
        val name = if (whatsApp) who.waName else who.igName!!
        val thread = if (group != null) "120363${group.hashCode().toLong().and(0xffffff)}@g.us" else who.jid
        val uri = who.uri.takeIf { whatsApp }
        val sender = RawPerson(if (odd == 1 && uri != null) null else name, uri = uri)
        val title = (group?.let { "$it: $name" } ?: name).takeUnless { odd == 2 }
        return RawNotification(
            key = if (whatsApp) "0|$app|1|$thread|10354" else "0|$app|64278|direct|$thread|10352",
            packageName = app, id = if (whatsApp) 1 else 64278, tag = thread.takeUnless { odd == 3 }, postTime = start + at,
            category = "msg", channelId = if (odd == 3) null else if (whatsApp) "individual_chat_defaults_21" else "ig_direct",
            shortcutId = thread.takeUnless { odd == 4 }, title = title, text = history.last().text.takeUnless { odd == 5 },
            conversationTitle = group, isGroupConversation = group != null,
            selfName = "Me".takeUnless { odd == 3 },
            // The last line may be the phone owner's own reply, which comes with no sender.
            messages = history.map { it.copy(sender = sender) } + listOfNotNull(RawMessage("#mine$at", start + at).takeIf { odd == 6 }),
            people = listOfNotNull(uri?.let { RawPerson(uri = it) }),
            extras = if (whatsApp) emptyMap() else mapOf("$log.sender_id" to who.account, "$log.intended_recipient_id" to "50000000001"),
        )
    }

    /** Nothing of theirs: these come under the same app and id as a chat. */
    private fun stray(app: String, kind: Int, at: Long): RawNotification {
        val key = "0|$app|1|null|10354"
        return when (kind) {
            0 -> RawNotification(key, app, id = 1, postTime = start + at)
            1 -> RawNotification(key, app, id = 1, postTime = start + at, isOngoing = true, category = "progress", title = "Sending video")
            2 -> RawNotification(key, app, id = 1, postTime = start + at, category = "msg", text = "2 new messages")
            3 -> RawNotification(key, app, id = 1, postTime = start + at, category = "msg", title = "", messages = listOf(RawMessage(null, 0, RawPerson())))
            else -> RawNotification(key, app, id = 1, postTime = start + at, category = "social", title = "Instagram", text = "someone liked your photo.")
        }
    }

    @Test
    fun `days of many people, groups, calls and restarts keep the promises`() {
        val secrets = listOf("room.ie", "Roomie", "Noor", "noor.k", "60000000001", "60000000002", "9876543210")
        repeat(12) { seed ->
            val random = Random(1000L + seed)
            val people = everyone()
            val rig = Rig(
                *(people.mapNotNull { it.contact } + flat).toTypedArray(),
                phonesOf = { if (it == link) listOf("9876543210") else if (it == noorLink) listOf("7000066666") else emptyList() },
            ) { it.copy(debugLogging = true) }
            var processor = rig.processor
            val unread = HashMap<String, List<RawMessage>>()
            var last: RawNotification? = null
            var now = 0L
            var next = 0
            // Messages by their number, which starts the text of each.
            val fromHidden = mutableSetOf<String>()
            val fromStrangers = mutableSetOf<String>()

            fun send(raw: RawNotification, replay: Boolean = false) = rig.post(raw, replay, processor)
            fun flush() = kotlinx.coroutines.runBlocking { processor.flush() }

            fun check() {
                flush()
                val contacts = rig.repository.contacts.value
                val open = rig.box(Box.INBOX) + rig.box(Box.QUIET)
                discreet(open, contacts).forEach { m ->
                    val shown = "${m.senderName} ${m.groupName}"
                    assertTrue("seed $seed, box: $shown", secrets.none { shown.contains(it, ignoreCase = true) })
                    assertFalse("seed $seed, ${m.text.take(8)} of theirs is in the open", m.text.substringBefore(' ') in fromHidden)
                }
                val kept = (open + rig.box(Box.VAULT)).map { it.text.substringBefore(' ') }.filter { it.startsWith("#") }
                assertEquals("seed $seed, stored twice", kept.distinct(), kept)
                rig.log().forEach { entry ->
                    val written = entry.raw.toString() + RawJson.encodeSamples(listOfNotNull(entry.sample))
                    secrets.forEach { assertFalse("seed $seed, $it in the log: ${entry.reason} $written", written.contains(it, ignoreCase = true)) }
                }
                // The copy for testing is decided as the real one was. What was new depends on what came before it.
                rig.log().mapNotNull { it.sample }.forEach { sample ->
                    val case = sample.cases.single()
                    val got = Expect.of(DefaultGuardEngine().decide(sample.raw, case.contacts, case.settings, case.active, case.replay))
                    assertEquals("seed $seed, copy of ${sample.raw}", Triple(case.expect.reason, case.expect.shade, case.expect.contact), Triple(got.reason, got.shade, got.contact))
                }
                val texts = rig.banners.map { banner ->
                    when (banner) {
                        is Banner.Private -> banner.text
                        is Banner.Person -> banner.text
                        is Banner.Group -> banner.text
                    }.substringBefore(' ')
                }.filter { it.startsWith("#") }
                assertEquals("seed $seed, shown twice", texts.distinct(), texts)
                assertTrue("seed $seed, the owner's own reply came back", (texts + kept).none { it.startsWith("#mine") })
                assertTrue("seed $seed, a banner for a stranger", texts.none { it in fromStrangers })
                rig.banners.filterIsInstance<Banner.Group>().forEach { banner ->
                    assertTrue("seed $seed, ${banner.senderName} on a banner", secrets.none { banner.senderName.contains(it, ignoreCase = true) })
                }
            }

            repeat(120) { step ->
                now += 4_000 + random.nextInt(100_000)
                val who = people[random.nextInt(people.size)]
                val app = if (who.igName != null && random.nextBoolean()) AppNames.INSTAGRAM else AppNames.WHATSAPP
                val at = "seed $seed, step $step"
                when (random.nextInt(14)) {
                    0, 1, 2, 3, 4, 5 -> {
                        val group = when (random.nextInt(6)) { 0 -> "Flat 12"; 1 -> "Night \u200Fקבוצה"; else -> null }
                            .takeIf { app == AppNames.WHATSAPP }
                        val number = "#${next++}"
                        // Each chat has its own unread pile, which the app posts again with every new line.
                        val pile = "$app ${who.jid} $group"
                        val history = (unread[pile].orEmpty() + RawMessage(number + filler[random.nextInt(filler.size)], start + now)).takeLast(5)
                        unread[pile] = history
                        // A title is the only thing that says who, once the sender has no name.
                        val odd = random.nextInt(12).let { if (it == 1 && who.uri == null) 0 else it }
                        val raw = chat(app, who, group, history, now, odd)
                        val hidden = who.hidden && (group == null || who.contact!!.includeGroups)
                        if (hidden) fromHidden += number
                        if (who.contact == null && group != "Flat 12") fromStrangers += number
                        val gone = send(raw)
                        if (hidden) assertTrue("$at: left in the shade: $raw", gone)
                        last = raw
                    }
                    6 -> last?.let { if (it.key in rig.shade.shown) send(it.copy(postTime = it.postTime + 500)) }
                    7 -> {
                        val ringing = random.nextBoolean()
                        val name = who.waName
                        val gone = send(
                            RawNotification(
                                key = "0|${AppNames.WHATSAPP}|call|${who.jid}", packageName = AppNames.WHATSAPP, postTime = start + now,
                                category = if (ringing) "call" else "missed_call", isOngoing = ringing, isClearable = !ringing,
                                title = name, text = if (ringing) "Incoming voice call" else "Missed voice call",
                                people = listOfNotNull(who.uri?.let { RawPerson(uri = it) }),
                            ),
                        )
                        if (who.hidden) assertEquals("$at: a call", !ringing, gone)
                    }
                    8 -> {
                        val other = stray(if (random.nextBoolean()) AppNames.WHATSAPP else AppNames.INSTAGRAM, random.nextInt(5), now)
                        // Sometimes over the top of the chat it shares an id with.
                        send(last?.takeIf { random.nextBoolean() }?.let { other.copy(key = it.key, packageName = it.packageName, id = it.id) } ?: other)
                    }
                    9 -> kotlinx.coroutines.runBlocking {
                        rig.repository.updateSettings { it.copy(guardOn = !it.guardOn) }
                    }
                    10 -> {
                        rig.locked = !rig.locked
                        if (!rig.locked) processor.unlocked()
                    }
                    // Android restarts the service: nothing is remembered, and what is in the shade is gone over.
                    11 -> if (random.nextInt(3) == 0) {
                        flush()
                        processor = rig.newProcessor()
                        val before = rig.banners.size
                        rig.shade.shown.values.toList().forEach { send(it, replay = true) }
                        assertEquals("$at: a restart announced something", before, rig.banners.size)
                        // Only what is still showing can come again unchanged.
                        last = last?.takeIf { it.key in rig.shade.shown }
                    }
                    // Read in the app.
                    12 -> unread.keys.filter { who.jid in it }.forEach { unread.remove(it) }
                    else -> if (step % 3 == 0) check()
                }
            }
            check()
            kotlinx.coroutines.runBlocking {
                rig.repository.clearDebugLog()
                Box.entries.forEach { rig.repository.clear(it) }
                rig.repository.contacts.value.forEach { rig.repository.deleteContact(it.id) }
            }
        }
    }
}
