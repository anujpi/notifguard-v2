package com.anuj.notifguard.service

import kotlinx.coroutines.flow.first
import com.anuj.notifguard.data.chat
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.RawMessage
import com.anuj.notifguard.core.RawPerson
import com.anuj.notifguard.COLLEGE
import com.anuj.notifguard.Fake
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.WatchedCrypto
import kotlinx.coroutines.withTimeout
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.core.PrivateReveal
import com.anuj.notifguard.core.RawJson
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.UNSURE
import com.anuj.notifguard.core.WORDLESS
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.overlay.Banner
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PipelineTest {

    private fun rig() = Rig(PRIYA, RAHUL, COLLEGE)

    private inline fun <reified T : Banner> Rig.onlyBanner() = banners.single() as T

    @Test
    fun `picked person direct message pings, shows a person banner and lands in the inbox`() {
        val rig = rig()
        assertFalse(rig.post(Fake.dm("Rahul", "coming?")))
        assertEquals(listOf("Rahul"), rig.pinged)
        val banner = rig.onlyBanner<Banner.Person>()
        assertEquals("WhatsApp", banner.appLabel)
        assertEquals("coming?", banner.text)
        val stored = rig.box(Box.INBOX).single()
        assertEquals("Rahul", stored.senderName)
        assertNull(stored.groupName)
        banner.onOpen()
        assertEquals(listOf(stored.notificationKey), rig.opened)
    }

    @Test
    fun `a picked group is announced by its real name with the sender`() {
        val rig = rig()
        assertFalse(rig.post(Fake.whatsAppGroup("CSE B 2027", "Aman", "lab moved to 3pm")))
        val banner = rig.onlyBanner<Banner.Group>()
        assertEquals("CSE B 2027", banner.groupName)
        assertEquals("Aman", banner.senderName)
        assertEquals("lab moved to 3pm", banner.text)
        assertEquals(listOf("CSE B 2027"), rig.pinged)
        assertEquals("CSE B 2027", rig.box(Box.INBOX).single().groupName)
        assertEquals(setOf("CSE B 2027", "Aman"), rig.seen().map { it.displayName }.toSet())
        val group = rig.seen().single { it.isGroup }
        assertTrue(group.handles.any { it.type == HandleType.SHORTCUT_ID && it.value.endsWith("@g.us") })
    }

    @Test
    fun `the private person writing in a picked group is not named on the banner`() {
        val rig = rig()
        rig.post(Fake.whatsAppGroup("CSE B 2027", "Priya", "notes are up"))
        val banner = rig.onlyBanner<Banner.Group>()
        assertEquals("Someone", banner.senderName)
        assertEquals("notes are up", banner.text)
    }

    @Test
    fun `an instagram group is labelled by name and a like is silent`() {
        val rig = Rig(PRIYA, RAHUL.copy(includeGroups = true))
        rig.post(Fake.instagramGroup("goa plan", "rahul.v", "tickets?"))
        val banner = rig.onlyBanner<Banner.Group>()
        assertEquals("goa plan", banner.groupName)
        assertEquals("Instagram", banner.appLabel)
        rig.post(Fake.instagramLike("someone_else"))
        assertEquals(1, rig.pinged.size)
    }

    @Test
    fun `instagram and telegram direct messages from a picked person`() {
        val rig = rig()
        rig.post(Fake.instagram("rahul.v", "sent you a reel"))
        rig.post(Fake.telegram("Rahul", "here"))
        assertEquals(listOf("Rahul", "Rahul"), rig.pinged)
        assertEquals(listOf("Instagram", "Telegram"), rig.banners.map { (it as Banner.Person).appLabel })
    }

    @Test
    fun `a telegram group is recognised from its negative id`() {
        val rig = Rig(RAHUL.copy(includeGroups = true))
        rig.post(Fake.telegram("Rahul", "meet?", group = "Hostel"))
        assertEquals("Hostel", rig.onlyBanner<Banner.Group>().groupName)
    }

    @Test
    fun `everyone else stays in the shade, silent, and goes to quiet`() {
        val rig = rig()
        assertFalse(rig.post(Fake.dm("Random Uncle", "good morning")))
        assertFalse(rig.post(Fake.whatsAppGroup("Family", "Mum", "dinner", time = 6100)))
        assertTrue(rig.pinged.isEmpty())
        assertTrue(rig.banners.isEmpty())
        assertEquals(2, rig.box(Box.QUIET).size)
        assertTrue(rig.box(Box.INBOX).isEmpty())
    }

    @Test
    fun `tuck away takes others out of the shade`() {
        val rig = Rig(PRIYA) { it.copy(othersMode = OthersMode.TUCK_AWAY) }
        assertTrue(rig.post(Fake.dm("Random Uncle", "good morning")))
        assertEquals(1, rig.box(Box.QUIET).size)
    }

    @Test
    fun `an ordinary notification does not make the whole shade be read again`() {
        val rig = rig()
        rig.post(Fake.plain("com.example.files", "Copying", "half way"))
        assertEquals(0, rig.shade.reads)
        rig.post(Fake.whatsAppSummary("Random: hi", "Other: yo"))
        assertTrue(rig.shade.reads <= 1)
    }

    @Test
    fun `private direct message is cancelled, vibrates, animates and goes to the vault only`() {
        val rig = rig()
        assertTrue(rig.post(Fake.dm("Priya", "miss you")))
        assertEquals(listOf("Priya Sharma"), rig.pinged)
        val banner = rig.onlyBanner<Banner.Private>()
        assertEquals("miss you", banner.text)
        assertEquals(1, banner.count)
        assertEquals(PrivateReveal.TAP_TO_PEEK, banner.reveal)
        assertEquals("miss you", rig.box(Box.VAULT).single().text)
        assertTrue(rig.box(Box.INBOX).isEmpty())
        assertTrue(rig.box(Box.QUIET).isEmpty())
        assertTrue(rig.seen().isEmpty())
    }

    @Test
    fun `an unsaved display name is still matched by the sender's tel uri`() {
        val rig = rig()
        val line = Fake.Line("P", "new phone who dis", 5000, uri = "tel:+919876543210")
        assertTrue(rig.post(Fake.whatsApp("P", line)))
        assertEquals(1, rig.box(Box.VAULT).size)
    }

    @Test
    fun `private instagram message and samsung missed call are hidden too`() {
        val rig = rig()
        assertTrue(rig.post(Fake.instagram("priya_x", "hi")))
        assertTrue(rig.post(Fake.missedCall("Priya")))
        assertEquals(2, rig.box(Box.VAULT).size)
        assertTrue(rig.seen().isEmpty())
    }

    @Test
    fun `missed call from a picked person pings`() {
        val rig = rig()
        assertFalse(rig.post(Fake.missedCall("Rahul")))
        assertEquals(listOf("Rahul"), rig.pinged)
        assertEquals("Phone", rig.onlyBanner<Banner.Person>().appLabel)
    }

    @Test
    fun `a ringing call is never touched, even from the private person`() {
        val rig = rig()
        assertFalse(rig.post(Fake.ringing("Priya")))
        assertTrue(rig.pinged.isEmpty())
        assertTrue(rig.banners.isEmpty())
    }

    @Test
    fun `replay after reconnect hides and stores without alerting`() {
        val rig = rig()
        assertTrue(rig.post(Fake.dm("Priya", "are you up"), replay = true))
        rig.post(Fake.dm("Rahul", "yo"), replay = true)
        assertTrue(rig.pinged.isEmpty())
        assertTrue(rig.banners.isEmpty())
        assertEquals(1, rig.box(Box.VAULT).size)
        assertEquals(1, rig.box(Box.INBOX).size)
    }

    @Test
    fun `reposts with history do not alert or store twice`() {
        val rig = rig()
        val one = Fake.Line("Rahul", "one", 5000)
        val two = Fake.Line("Rahul", "two", 5100)
        rig.post(Fake.whatsApp("Rahul", one))
        rig.post(Fake.whatsApp("Rahul", one))
        rig.post(Fake.whatsApp("Rahul", one, two))
        rig.post(Fake.whatsApp("Rahul", one, two, Fake.Line(null, "my reply", 5200)))
        assertEquals(2, rig.pinged.size)
        assertEquals(listOf("two", "one"), rig.box(Box.INBOX).map { it.text })
    }

    @Test
    fun `a restarted process replaying old notifications does not duplicate stored rows`() {
        val rig = rig()
        rig.post(Fake.dm("Priya", "hello"))
        assertEquals(1, rig.box(Box.VAULT).size)
        val restarted = rig.newProcessor()
        assertTrue(rig.post(Fake.dm("Priya", "hello"), replay = true, through = restarted))
        runBlocking { restarted.flush() }
        assertEquals(1, rig.box(Box.VAULT).size)
    }

    @Test
    fun `summary naming her is cancelled when it holds nothing else`() {
        val rig = rig()
        assertTrue(rig.post(Fake.whatsAppSummary("Priya: hey", "Priya: you there")))
        assertTrue(rig.pinged.isEmpty())
    }

    @Test
    fun `summary naming her waits for other chats, then goes once they are removed`() {
        val rig = rig()
        val other = Fake.dm("Random Uncle", "good morning")
        rig.post(other)
        assertTrue(rig.post(Fake.dm("Priya", "hey")))
        val summary = Fake.whatsAppSummary("Priya: hey", "Random Uncle: good morning")
        assertFalse(rig.post(summary))
        assertTrue(summary.key in rig.shade.shown)
        rig.remove(other)
        assertTrue(summary.key in rig.shade.cancelled)
    }

    @Test
    fun `locked phone holds her banner until unlock and shows one with the count`() {
        val rig = rig()
        rig.locked = true
        val one = Fake.Line("Priya", "one", 5000)
        rig.post(Fake.whatsApp("Priya", one))
        rig.post(Fake.whatsApp("Priya", one, Fake.Line("Priya", "two", 5100)))
        assertTrue(rig.banners.isEmpty())
        assertEquals(2, rig.pinged.size)
        rig.locked = false
        rig.processor.unlocked()
        val banner = rig.onlyBanner<Banner.Private>()
        assertEquals("two", banner.text)
        assertEquals(2, banner.count)
        rig.processor.unlocked()
        assertEquals(1, rig.banners.size)
    }

    @Test
    fun `locked phone still pings for picked people but shows no banner`() {
        val rig = rig()
        rig.locked = true
        rig.post(Fake.dm("Rahul", "call me"))
        assertEquals(listOf("Rahul"), rig.pinged)
        rig.processor.unlocked()
        assertTrue(rig.banners.isEmpty())
    }

    @Test
    fun `guard off silences nobody but still hides the private person`() {
        val rig = Rig(PRIYA, RAHUL) { it.copy(guardOn = false, othersMode = OthersMode.TUCK_AWAY) }
        assertFalse(rig.post(Fake.dm("Rahul", "hi")))
        assertFalse(rig.post(Fake.dm("Random Uncle", "hi", time = 5001)))
        assertTrue(rig.pinged.isEmpty())
        assertTrue(rig.post(Fake.dm("Priya", "hi", time = 5002)))
        assertEquals(1, rig.box(Box.VAULT).size)
    }

    @Test
    fun `allowed apps and reminders get the default ping`() {
        val rig = Rig { it.copy(allowedPackages = setOf("com.bank")) }
        rig.post(Fake.plain("com.bank", "Bank", "OTP 1234"))
        rig.post(Fake.plain("com.sec.android.app.clockpackage", "Alarm", "Wake up", id = 2, category = "alarm"))
        assertEquals(listOf("default", "default"), rig.pinged)
    }

    @Test
    fun `app noise stays quiet`() {
        val rig = rig()
        rig.post(Fake.plain("com.swiggy", "Offer", "50% off"))
        rig.post(Fake.plain(AppNames.WHATSAPP, "WhatsApp", "Checking for new messages", id = 8))
        assertTrue(rig.pinged.isEmpty())
        assertTrue(rig.banners.isEmpty())
    }

    @Test
    fun `debug log and seen senders never name her`() {
        val rig = Rig(PRIYA, RAHUL, COLLEGE) { it.copy(debugLogging = true) }
        rig.post(Fake.dm("Priya", "our secret"))
        rig.post(Fake.instagram("priya_x", "our secret"))
        rig.post(Fake.missedCall("Priya"))
        rig.post(Fake.whatsAppGroup("CSE B 2027", "Priya", "class at 9"))
        rig.post(Fake.whatsAppSummary("Priya: our secret", "Random Uncle: hi"))
        val log = rig.log()
        assertEquals(5, log.size)
        val all = RawJson.encodeList(log.map { it.raw })
        assertFalse(all, all.contains("our secret"))
        // She spoke in a normal group, which is not hidden; every other entry must be clean.
        val hidden = RawJson.encodeList(log.map { it.raw }.filterNot { it.conversationTitle == "CSE B 2027" })
        assertFalse(hidden, hidden.contains("priya", ignoreCase = true))
        assertFalse(rig.seen().any { it.displayName.contains("priya", ignoreCase = true) })
        assertFalse(rig.seen().flatMap { it.handles }.any { it.value.contains("priya", ignoreCase = true) })
    }

    @Test
    fun `her number keeps her out of seen senders even under another name in a group`() {
        val rig = Rig(PRIYA.copy(handles = PRIYA.handles.filter { it.type == HandleType.PHONE }))
        rig.post(Fake.whatsAppGroup("Hostel", "PS", "hi all", uri = "tel:+919876543210"))
        assertEquals(listOf("Hostel"), rig.seen().map { it.displayName })
    }

    @Test
    fun `nothing on disk holds her name, number or words in the clear`() {
        val rig = Rig(PRIYA, RAHUL, COLLEGE) { it.copy(debugLogging = true) }
        rig.post(Fake.dm("Priya", "our secret plan"))
        rig.post(Fake.instagram("priya_x", "our secret plan"))
        rig.post(Fake.whatsAppGroup("Trek gang", "Priya", "bring torches"))
        rig.box(Box.VAULT)
        rig.log()
        val files = rig.context.getDatabasePath("guard.db").parentFile!!.listFiles()!!.toList() +
            File(rig.context.applicationInfo.dataDir, "shared_prefs").listFiles().orEmpty()
        assertTrue(files.any { it.length() > 0 })
        for (file in files) {
            val bytes = String(file.readBytes(), Charsets.ISO_8859_1)
            for (secret in listOf("Priya", "priya_x", "98765", "our secret", "torches", "Trek gang")) {
                assertFalse("$secret in ${file.name}", bytes.contains(secret, ignoreCase = true))
            }
        }
    }

    @Test
    fun `making someone private moves their history to the vault and forgets them as seen`() {
        val rig = Rig(RAHUL)
        rig.post(Fake.dm("Neha", "quiet one"))
        rig.post(Fake.dm("Rahul", "inbox one", time = 5001))
        rig.post(Fake.whatsAppGroup("Family", "Neha", "group line"))
        assertEquals(2, rig.box(Box.QUIET).size)
        assertTrue(rig.seen().any { it.displayName == "Neha" })
        runBlocking {
            rig.repository.saveContact(PRIYA.copy(name = "Neha", handles = emptyList()))
            val rahul = rig.repository.contacts.value.first { it.name == "Rahul" }
            rig.repository.saveContact(rahul.copy(tier = Tier.PRIVATE))
        }
        assertEquals(setOf("quiet one", "inbox one"), rig.box(Box.VAULT).map { it.text }.toSet())
        assertEquals(listOf("group line"), rig.box(Box.QUIET).map { it.text })
        assertTrue(rig.box(Box.INBOX).isEmpty())
        assertFalse(rig.seen().any { it.displayName == "Neha" || it.displayName == "Rahul" })
        runBlocking { rig.repository.contacts.value.forEach { rig.repository.deleteContact(it.id) } }
        // Their vault goes with them.
        assertTrue(rig.box(Box.VAULT).isEmpty())
        assertTrue(rig.repository.contacts.value.isEmpty())
    }

    @Test
    fun `notifications wait until contacts are loaded`() {
        val rig = rig()
        val gate = CompletableDeferred<Unit>()
        val slow = object : GuardRepository by rig.repository {
            override suspend fun awaitReady() = gate.await()
        }
        val processor = rig.newProcessor(slow)
        assertFalse(rig.post(Fake.dm("Priya", "early"), through = processor))
        gate.complete(Unit)
        assertEquals(1, rig.shade.cancelled.size)
    }

    @Test
    fun `the preferred reveal reaches her banner`() {
        val rig = Rig(PRIYA) { it.copy(privateReveal = PrivateReveal.ANIMATION_ONLY, bannersOn = false) }
        rig.post(Fake.dm("Priya", "psst"))
        assertEquals(PrivateReveal.ANIMATION_ONLY, rig.onlyBanner<Banner.Private>().reveal)
    }

    private val zoya = Contact(
        name = "Zoya", tier = Tier.PRIVATE, privateStyle = PrivateStyle.STARDUST, symbol = "🌙",
        handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Zoya")),
    )

    @Test
    fun `each private person is hidden, filed and animated as their own`() {
        val rig = Rig(PRIYA, zoya, COLLEGE)
        assertTrue(rig.post(Fake.dm("Priya", "one")))
        assertTrue(rig.post(Fake.dm("Zoya", "two", time = 5001)))
        val shown = rig.banners.map { it as Banner.Private }
        assertEquals(listOf("Priya Sharma" to PrivateStyle.AFTERGLOW, "Zoya" to PrivateStyle.STARDUST), shown.map { it.contact.name to it.contact.privateStyle })
        assertEquals(mapOf("one" to shown[0].contact.id, "two" to shown[1].contact.id), rig.box(Box.VAULT).associate { it.text to it.contactId })
        assertTrue(rig.seen().isEmpty())
        // A summary naming either of them goes, and neither is named in someone else's group.
        listOf("Priya", "Zoya").forEach { assertTrue(it, rig.post(Fake.whatsAppSummary("$it: hi"))) }
        rig.banners.clear()
        rig.post(Fake.whatsAppGroup("CSE B 2027", "Zoya", "notes are up"))
        assertEquals("Someone", (rig.banners.single() as Banner.Group).senderName)
    }

    @Test
    fun `everyone private who wrote while locked plays after unlocking`() {
        val rig = Rig(PRIYA, zoya)
        rig.locked = true
        rig.post(Fake.dm("Priya", "one"))
        rig.post(Fake.dm("Zoya", "two", time = 5001))
        rig.post(Fake.dm("Priya", "three", time = 5002))
        assertTrue(rig.banners.isEmpty())
        rig.locked = false
        rig.processor.unlocked()
        assertEquals(listOf(Triple("Priya Sharma", "three", 2), Triple("Zoya", "two", 1)), rig.banners.map { it as Banner.Private }.map { Triple(it.contact.name, it.text, it.count) })
        rig.processor.unlocked()
        assertEquals(2, rig.banners.size)
    }

    @Test
    fun `while locked the lock screen counts private messages and nobody else's`() {
        val rig = Rig(PRIYA, RAHUL) { it.copy(debugLogging = true) }
        rig.locked = true
        rig.post(Fake.dm("Rahul", "hey"))
        assertNull(rig.onLock)
        rig.post(Fake.dm("Priya", "one", time = 6_000))
        rig.post(Fake.dm("Priya", "two", time = 7_000))
        assertEquals(2, rig.onLock)
        assertEquals("and it buzzes", 2, rig.pinged.count { it == PRIYA.name })
        assertTrue(rig.log().count { "The lock screen says so" in it.reason } == 2)
        rig.locked = false
        rig.processor.unlocked()
        assertNull(rig.onLock)
        assertEquals(1, rig.banners.size)
        // In use, the banner is enough.
        rig.post(Fake.dm("Priya", "three", time = 8_000))
        assertNull(rig.onLock)

        rig.locked = true
        rig.notesAllowed = false
        rig.post(Fake.dm("Priya", "four", time = 9_000))
        assertTrue(rig.log().any { "notifications are off" in it.reason })
        rig.notesAllowed = true
        runBlocking { rig.repository.updateSettings { it.copy(privateOnLock = false) } }
        rig.post(Fake.dm("Priya", "five", time = 10_000))
        assertNull(rig.onLock)
    }

    @Test
    fun `the log of a ping says where the time went`() {
        val rig = Rig(RAHUL) { it.copy(debugLogging = true) }
        rig.post(Fake.dm("Rahul", "hey"))
        rig.post(Fake.dm("Somebody", "hi", time = 5001))
        val reasons = rig.log().map { it.reason }
        assertTrue(reasons.toString(), reasons.any { Regex("picked-direct\\.( Sent to posted: \\d+ ms\\.)? Posted to here: \\d+ ms\\. Raku: \\d+ ms\\. No banner of its own.*").matches(it) })
        assertTrue(reasons.toString(), "silenced" in reasons)
    }

    @Test
    fun `the log of a ping says when it was on screen`() {
        val rig = Rig(RAHUL) { it.copy(debugLogging = true) }
        rig.firstFrame = CompletableDeferred(42L)
        rig.post(Fake.dm("Rahul", "hey"))
        val reason = rig.log().single().reason
        assertTrue(reason, reason.endsWith("ms. On screen: 42 ms"))
    }

    /** The shape of a real one: a fifth unread message in one Instagram chat, some time after the others, which showed only the spot by the camera. */
    @Test
    fun `the log says what became of a private animation`() {
        val rig = Rig(linked) { it.copy(debugLogging = true) }
        val start = 1_000_000L
        val times = listOf(0L, 458_640, 470_252, 481_703, 560_259).map { start + it }
        fun update(n: Int) = instagram("Priya N", times[n - 1] + 11_627).copy(
            onlyAlertOnce = true, template = "MessagingStyle",
            messages = times.take(n).mapIndexed { i, t -> RawMessage("m$i", t, RawPerson("Priya N")) },
        )
        for (n in 1..4) assertTrue(rig.postRaw(update(n)))
        rig.firstFrame = CompletableDeferred(126L)
        rig.animation = CompletableDeferred("Animation: 96 pictures in 1610 ms, never seen on the screen")
        assertTrue(rig.postRaw(update(5)))
        assertEquals("every one of them gets its animation", 5, rig.banners.size)
        val reason = rig.log().map { it.reason }.single { "Animation" in it }
        assertTrue(reason, "On screen: 126 ms" in reason && reason.endsWith("Animation: 96 pictures in 1610 ms, never seen on the screen"))
    }

    private val linked = PRIYA.copy(handles = listOf(Handle(AppNames.INSTAGRAM, HandleType.NAME, "Priya N")))

    private fun instagram(title: String, time: Long, sender: String = "60000000001") = RawNotification(
        key = "0|${AppNames.INSTAGRAM}|64278|direct|1|10352", packageName = AppNames.INSTAGRAM, postTime = time, category = "msg",
        title = title, text = "hey $time",
        extras = mapOf("com.instagram.android.igns.logging.sender_id" to sender),
    )

    private fun Rig.postRaw(raw: RawNotification): Boolean {
        shade.shown[raw.key] = raw
        processor.process(raw, shade)
        runBlocking { processor.flush() }
        return raw.key !in shade.shown
    }

    @Test
    fun `a private person on Instagram stays hidden when the name it shows changes`() {
        val rig = Rig(linked)
        assertTrue(rig.postRaw(instagram("Priya N", 1)))
        assertTrue(rig.postRaw(instagram("priya_n.07", 2)))
        assertEquals(listOf("hey 1", "hey 2"), rig.box(Box.VAULT).map { it.text }.sorted())
        assertFalse(rig.postRaw(instagram("kabir", 3, sender = "60000000002")))
        // The first account stays, so somebody else with the same name is not taken for them later.
        assertEquals(
            listOf("60000000001"),
            rig.repository.contacts.value.single().handles.filter { it.type == HandleType.PERSON_KEY }.map { it.value },
        )
    }

    @Test
    fun `an account is not learned from the name he made up for them`() {
        val rig = Rig(PRIYA.copy(name = "Aarav", handles = emptyList()))
        assertTrue(rig.postRaw(instagram("Aarav", 1)))
        assertTrue(rig.repository.contacts.value.single().handles.isEmpty())
    }

    @Test
    fun `a removal that Android drops is asked for again, and the log says so`() {
        val rig = Rig(linked) { it.copy(debugLogging = true) }
        rig.shade.ignores = 2
        assertTrue(rig.postRaw(instagram("Priya N", 1).copy(importance = 4)))
        val reason = rig.log().single().reason
        assertTrue(reason, reason.endsWith(". Instagram's own pop-up is on and may flash first. Its notification is gone, after 3 tries"))
        rig.shade.ignores = 100
        assertFalse(rig.postRaw(instagram("Priya N", 2)))
        assertTrue(rig.log().any { it.reason.endsWith("Its notification would not go") })
    }

    private val roommateJid = "65500000000001@lid"

    /** What WhatsApp posts, and nothing else, when several chats are unread. */
    private fun line(count: Int, at: Long, name: String? = null, jid: String = roommateJid, uri: String? = null) = Fake.sbn(
        AppNames.WHATSAPP,
        androidx.core.app.NotificationCompat.Builder(androidx.test.core.app.ApplicationProvider.getApplicationContext(), "individual_chat_defaults_21")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("WhatsApp").setContentText("$count messages from 4 chats")
            .setCategory("msg").setShortcutId(jid)
            .addPerson(androidx.core.app.Person.Builder().setName(name).setUri(uri).build())
            .build(),
        postTime = at,
    )

    @Test
    fun `whatsapp's line for all chats counts as a message from whoever wrote last`() {
        val link = "content://com.android.contacts/contacts/lookup/0r7-3F2D/7"
        val roommate = Contact(name = "Roomie", tier = Tier.PRIVATE, handles = listOf(Handle(AppNames.WHATSAPP, HandleType.PHONE, "98765 43210")))
        val rig = Rig(roommate, phonesOf = { if (it == link) listOf("9876543210") else emptyList() }) { it.copy(debugLogging = true) }
        assertTrue(rig.post(line(6, 1_000_000, uri = link)))
        assertEquals(1, rig.banners.size)
        assertEquals(listOf("Roomie"), rig.pinged)
        assertEquals(1, rig.box(Box.VAULT).size)
        // The same again is nothing new, but still goes. Fewer may be a chat read elsewhere or hide a new one: kept, with no banner.
        assertTrue(rig.post(line(6, 1_005_000, uri = link)))
        assertTrue(rig.post(line(4, 1_010_000, uri = link)))
        assertEquals(1, rig.banners.size)
        assertTrue(rig.post(line(5, 1_020_000, uri = link)))
        assertEquals(2, rig.banners.size)
        assertEquals(3, rig.box(Box.VAULT).size)
        assertTrue(rig.log().all { it.reason.startsWith("private-line") })
    }

    @Test
    fun `whatsapp's line from a stranger is still only a line`() {
        val rig = Rig(Contact(name = "Roomie", handles = listOf(Handle(AppNames.WHATSAPP, HandleType.SHORTCUT_ID, roommateJid))))
        rig.post(line(3, 1_000_000, name = "Stranger", jid = "65500000000002@lid"))
        assertTrue(rig.banners.isEmpty())
        rig.post(line(4, 1_010_000, name = "Someone"))
        assertEquals(listOf("Roomie"), rig.pinged)
        assertEquals(1, rig.box(Box.INBOX).size)
    }

    @Test
    fun `a message told by both the chat and the line pings once`() {
        val rig = Rig(Contact(name = "Roomie", tier = Tier.PRIVATE, handles = listOf(Handle(AppNames.WHATSAPP, HandleType.SHORTCUT_ID, roommateJid))))
        rig.post(Fake.whatsApp("Roomie", Fake.Line("Roomie", "hey", 999_000), jid = roommateJid))
        rig.post(line(3, 1_000_500, name = "Roomie"))
        assertEquals(1, rig.banners.size)
        assertEquals("hey", rig.box(Box.VAULT).single().text)
    }

    private val lidRoommate = Contact(name = "Roomie", tier = Tier.PRIVATE, handles = listOf(Handle(AppNames.WHATSAPP, HandleType.SHORTCUT_ID, roommateJid)))

    @Test
    fun `as many messages as last time is still a new one, later or from somebody else`() {
        val rig = Rig(lidRoommate)
        rig.post(line(2, 1_000_000, name = "Roomie"))
        rig.post(line(2, 1_000_000 + 3_600_000, name = "Roomie"))
        assertEquals(2, rig.banners.size)
        rig.post(line(3, 5_000_000, name = "Stranger", jid = "65500000000002@lid"))
        rig.post(line(3, 5_020_000, name = "Roomie"))
        assertEquals(3, rig.banners.size)
        assertEquals(3, rig.box(Box.VAULT).size)
    }

    @Test
    fun `a second quick message that only the line tells of is not taken for the first`() {
        val rig = Rig(lidRoommate)
        rig.post(Fake.whatsApp("Roomie", Fake.Line("Roomie", "hey", 999_000), jid = roommateJid))
        rig.post(line(3, 1_000_200, name = "Roomie"))
        rig.post(line(4, 1_002_000, name = "Roomie"))
        assertEquals(2, rig.banners.size)
        assertEquals(2, rig.box(Box.VAULT).size)
    }

    @Test
    fun `the words replace the line that came just before them`() {
        val rig = Rig(lidRoommate)
        rig.post(line(3, 999_000, name = "Roomie"))
        rig.post(Fake.whatsApp("Roomie", Fake.Line("Roomie", "hey", 999_000), jid = roommateJid))
        assertEquals("hey", rig.box(Box.VAULT).single().text)
        assertEquals(1, rig.banners.size)
    }

    @Test
    fun `when the count grew by more than was heard, the line tells of another message`() {
        val rig = Rig(lidRoommate)
        rig.post(line(3, 900_000, name = "Stranger", jid = "65500000000002@lid"))
        rig.post(Fake.whatsApp("Roomie", Fake.Line("Roomie", "hi", 999_000), jid = roommateJid))
        // Two more than before, and only one of them came by itself.
        rig.post(line(5, 1_001_500, name = "Roomie"))
        assertEquals(2, rig.banners.size)
        assertEquals(2, rig.box(Box.VAULT).size)
    }

    @Test
    fun `fewer messages from a private person soon after are kept once, without a ping`() {
        val rig = Rig(lidRoommate)
        rig.post(line(7, 1_000_000, name = "Roomie"))
        assertTrue(rig.post(line(3, 1_040_000, name = "Roomie")))
        assertTrue(rig.post(line(2, 1_045_000, name = "Roomie")))
        assertEquals(1, rig.banners.size)
        assertEquals(1, rig.pinged.size)
        assertEquals(listOf(WORDLESS, UNSURE), rig.box(Box.VAULT).sortedBy { it.time }.map { it.text })
        rig.post(line(3, 1_050_000, name = "Roomie"))
        assertEquals(2, rig.banners.size)
    }

    @Test
    fun `a banner that came without words gets them`() {
        val rig = Rig(lidRoommate)
        rig.post(line(3, 999_000, name = "Roomie"))
        assertEquals(WORDLESS, (rig.banners.single() as Banner.Private).text)
        rig.post(Fake.whatsApp("Roomie", Fake.Line("Roomie", "hey", 999_000), jid = roommateJid))
        assertEquals("hey", (rig.banners.single() as Banner.Private).text)

        val locked = Rig(lidRoommate).apply { locked = true }
        locked.post(line(3, 999_000, name = "Roomie"))
        locked.post(Fake.whatsApp("Roomie", Fake.Line("Roomie", "hey", 999_000), jid = roommateJid))
        locked.locked = false
        locked.processor.unlocked()
        assertEquals("hey", (locked.banners.single() as Banner.Private).text)
    }

    @Test
    fun `a line left in the shade is not swept away later`() {
        val rig = Rig(lidRoommate.copy(handles = lidRoommate.handles + Handle(AppNames.WHATSAPP, HandleType.NAME, "Roomie")))
        assertFalse(rig.post(line(3, 1_000_000, name = "Roomie", jid = "120363000000000001@g.us")))
        rig.processor.removed(rig.shade)
        assertTrue(rig.shade.cancelled.isEmpty())
    }

    @Test
    fun `her writing in a group is not her writing to him`() {
        val rig = Rig(lidRoommate.copy(handles = lidRoommate.handles + Handle(AppNames.WHATSAPP, HandleType.NAME, "Roomie")))
        assertFalse(rig.post(line(3, 1_000_000, name = "Roomie", jid = "120363000000000001@g.us")))
        assertTrue(rig.banners.isEmpty() && rig.box(Box.VAULT).isEmpty())
    }

    @Test
    fun `in a group hidden for her, somebody else writing next brings nothing back and is not taken for her`() {
        val rig = Rig(Contact(name = "Roomie", tier = Tier.PRIVATE, includeGroups = true, handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Roomie"))))
        val first = com.anuj.notifguard.core.RawMessage("secret", 1_000, com.anuj.notifguard.core.RawPerson("Roomie"))
        val next = com.anuj.notifguard.core.RawMessage("ok", 9_000, com.anuj.notifguard.core.RawPerson("Kabir"))
        fun gang(vararg m: com.anuj.notifguard.core.RawMessage) = com.anuj.notifguard.core.RawNotification(
            key = "k", packageName = AppNames.WHATSAPP, category = "msg", postTime = m.last().time, title = "Gang", conversationTitle = "Gang",
            isGroupConversation = true, messages = m.toList(), text = m.last().text,
        )
        assertTrue(rig.post(gang(first)))
        assertTrue(rig.post(gang(first, next)))
        assertEquals(1, rig.banners.size)
        assertEquals(setOf("secret", "ok"), rig.box(Box.VAULT).map { it.text }.toSet())
    }

    @Test
    fun `whatever leaves the shade is kept, without words or with the same words again`() {
        val rig = Rig(Contact(name = "Roomie", tier = Tier.PRIVATE))
        fun plain(text: String?, at: Long) = com.anuj.notifguard.core.RawNotification(
            key = "k", packageName = AppNames.TELEGRAM, category = "msg", postTime = at, title = "Roomie", text = text, onlyAlertOnce = true,
        )
        assertTrue(rig.post(plain(null, 1_000)))
        assertTrue(rig.post(plain("ok", 10_000)))
        assertTrue(rig.post(plain("ok", 12_000)))
        assertTrue(rig.post(plain("ok", 310_000)))
        assertEquals(listOf("ok", "ok", "New message"), rig.box(Box.VAULT).map { it.text })
        assertEquals(3, rig.banners.size)
    }

    @Test
    fun `the log hides whoever the line is about, under any name`() {
        val rig = Rig(lidRoommate) { it.copy(debugLogging = true) }
        rig.post(line(3, 1_000_000, name = "Real Name"))
        val logged = rig.log().single().raw.toString()
        assertTrue(logged, "Real Name" !in logged && roommateJid !in logged)
    }

    @Test
    fun `opening one app's chat leaves the other app's messages unread`() {
        val rig = Rig(lidRoommate.copy(handles = lidRoommate.handles + Handle(AppNames.INSTAGRAM, HandleType.NAME, "Roomie")))
        rig.post(Fake.instagram("Roomie", "reel"))
        rig.post(Fake.whatsApp("Roomie", Fake.Line("Roomie", "hey", 999_000), jid = roommateJid))
        (rig.banners.last() as Banner.Private).onOpen()
        assertEquals(listOf("reel"), rig.box(Box.VAULT).filter { !it.read }.map { it.text })
    }

    @Test
    fun `someone not looked up yet holds nobody else up`() {
        val link = "content://com.android.contacts/contacts/lookup/0r7-3F2D/7"
        val roommate = Contact(name = "Roomie", handles = listOf(Handle(AppNames.WHATSAPP, HandleType.PHONE, "98765 43210")))
        val mum = Contact(name = "Mum", handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Mum")))
        val known = java.util.concurrent.ConcurrentHashMap<String, List<String>>()
        val slow = java.util.concurrent.CountDownLatch(1)
        val rig = Rig(roommate, mum, phonesOf = { known.getOrPut(it) { slow.await(); listOf("9876543210") } })
        val processor = rig.newProcessor(phonesKnown = { known[it] }, reading = kotlinx.coroutines.Dispatchers.IO)
        rig.post(line(2, 1_000_000, uri = link), through = processor)
        rig.post(Fake.dm("Mum", "dinner"), through = processor)
        assertEquals(listOf("Mum"), rig.pinged.toList())
        slow.countDown()
        repeat(200) { if (rig.pinged.size < 2) Thread.sleep(10) }
        assertEquals(listOf("Mum", "Roomie"), rig.pinged.toList())
    }

    @Test
    fun `off for a while ends on time, even for the message that comes first`() {
        val now = System.currentTimeMillis()
        val rig = Rig(RAHUL.switched(false, now - 1_000), COLLEGE.switched(false, now + 600_000), settings = { it.guard(false, now - 1_000) })
        rig.post(Fake.dm("Rahul", "back?"))
        rig.post(Fake.whatsAppGroup("CSE B 2027", "Aman", "lab moved"))
        assertEquals(listOf("Rahul"), rig.pinged)
        runBlocking { rig.repository.plugBack(now) }
        assertTrue(rig.repository.settings.value.guardOn)
        assertNull(rig.repository.settings.value.guardBackAt)
        assertEquals(listOf(true, false), rig.repository.contacts.value.map { it.enabled })
        assertEquals(now + 600_000, runBlocking { rig.repository.nextBack().first() })
    }

    @Test
    fun `an answer is filed under the chat its message is filed under`() {
        val rig = rig()
        fun post(sbn: android.service.notification.StatusBarNotification) {
            val intent = android.app.PendingIntent.getBroadcast(rig.context, sbn.key.hashCode(), android.content.Intent("reply"), android.app.PendingIntent.FLAG_MUTABLE)
            val action = android.app.Notification.Action.Builder(null as android.graphics.drawable.Icon?, "Reply", intent)
                .addRemoteInput(android.app.RemoteInput.Builder("t").build()).build()
            rig.replies.offer(sbn.key, RawExtractor.extract(sbn).postTime, action)
            rig.post(sbn)
        }
        post(Fake.dm("Rahul", "coming?"))
        post(Fake.whatsAppGroup("CSE B 2027", "Aman", "lab moved to 3pm"))
        post(Fake.dm("Stranger", "hi"))
        post(Fake.dm("Priya", "call me"))
        val filed = (rig.box(Box.INBOX) + rig.box(Box.VAULT)).mapNotNull { it.chat }.toSet()
        assertEquals(3, filed.size)
        assertEquals(filed, rig.replies.answerable.value)
        val rahul = filed.single { it.contactId == rig.repository.contacts.value.first { c -> c.name == "Rahul" }.id }
        runBlocking { rig.repository.markRead(Box.INBOX, rahul) }
        assertEquals(1, rig.box(Box.INBOX).count { !it.read })
    }

    @Test
    fun `whoever is known by number alone is silent while off too`() {
        val link = "content://com.android.contacts/contacts/lookup/0r7-3F2D/7"
        val hour = java.time.LocalTime.now().hour
        val roommate = Contact(name = "Roomie", handles = listOf(Handle(AppNames.WHATSAPP, HandleType.PHONE, "98765 43210")))
        fun rig(contact: Contact) = Rig(contact, phonesOf = { if (it == link) listOf("9876543210") else emptyList() }) { it.copy(allowedPackages = setOf(AppNames.WHATSAPP)) }
        val message = RawNotification(
            key = "k", packageName = AppNames.WHATSAPP, postTime = 1_000_000, title = "R", text = "awake?",
            messages = listOf(com.anuj.notifguard.core.RawMessage("awake?", 1_000_000, RawPerson("R", uri = link))), people = listOf(RawPerson("R", uri = link)),
        )
        val night = rig(roommate.copy(nightFrom = hour, nightTo = (hour + 2) % 24))
        night.post(message)
        assertTrue(night.pinged.isEmpty())
        assertEquals(listOf("awake?"), night.box(Box.INBOX).map { it.text })
        val off = rig(roommate.copy(enabled = false))
        off.post(message)
        assertTrue(off.pinged.isEmpty())
    }

    @Test
    fun `off at night is silent at night only`() {
        val hour = java.time.LocalTime.now().hour
        val asleep = Rig(RAHUL.copy(nightFrom = hour, nightTo = (hour + 2) % 24))
        asleep.post(Fake.dm("Rahul", "awake?"))
        assertTrue(asleep.pinged.isEmpty())
        assertTrue(asleep.banners.isEmpty())
        // It waits under their name for the morning.
        assertEquals(listOf("awake?"), asleep.box(Box.INBOX).map { it.text })
        assertEquals(asleep.repository.contacts.value.single().id, asleep.box(Box.INBOX).single().contactId)
        val awake = Rig(RAHUL.copy(nightFrom = (hour + 2) % 24, nightTo = (hour + 4) % 24))
        awake.post(Fake.dm("Rahul", "awake?"))
        assertEquals(listOf("Rahul"), awake.pinged)
    }

    @Test
    fun `while what is saved can't be read nothing is taken, and once it can everything is judged`() {
        val crypto = WatchedCrypto()
        // With the Quiet box on, where a stranger's is taken out of the shade.
        Rig(PRIYA, RAHUL, crypto = crypto) { it.copy(othersMode = OthersMode.TUCK_AWAY) }.repository.close()
        crypto.withheld = true
        val rig = Rig(crypto = crypto)
        assertTrue(rig.repository.locked.value)
        val private = Fake.dm("Priya", "window seat")
        val stranger = Fake.dm("Neha", "hello", time = 5001)
        assertFalse(rig.post(private))
        assertFalse(rig.post(stranger))
        assertFalse(rig.post(Fake.dm("Rahul", "coming?", time = 5002)))
        assertTrue(rig.banners.isEmpty() && rig.pinged.isEmpty())

        crypto.withheld = false
        runBlocking { withTimeout(15_000) { rig.repository.locked.first { !it } } }
        assertTrue(rig.post(private, replay = true))
        assertTrue(rig.post(stranger, replay = true))
        assertEquals(listOf("window seat"), rig.box(Box.VAULT).map { it.text })
        assertEquals(listOf("hello"), rig.box(Box.QUIET).map { it.text })
    }
}
