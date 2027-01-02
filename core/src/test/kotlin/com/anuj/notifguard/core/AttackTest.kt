package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What got past version 1.5.2 before it was released. */
class AttackTest {
    @Test fun `codes are known however they are written`() {
        listOf(
            "482 913 is your Instagram code. Don't share it.", "Your OTP is 48-29-13", "OTP 4 8 2 9 1 3", "code: 482.913", "your code 4829 1377",
            "OTP is AB12CD", "Your card is blocked, login code A7X-92K", "आपका कोड 482913 है", "482913 हा तुमचा सत्यापन कोड आहे", "OTPs: 482913", "TOTP 482913",
            "2FA: 482913", "O T P 482913", "one\u2011time password 482913", "Use 482913 to log in", "Enter 482913 to verify your number",
            "आपका ओटीपी ४८२९१३ है", "482913. Do not share it with anyone",
        ).forEach { assertTrue(it, OneTimeCode.isIn(it)) }
    }

    @Test fun `other numbers and codes stay what they are`() {
        listOf(
            "call me on 98765 43210", "class code 7ABC2K", "use code SAVE20", "the code for CS101 is on the site", "room 204, block B", "see you at 10 30",
            "my pin code is 400076", "Rs 4,500 for the trip", "exam on 20 03 2027", "lol", "error code 50012", "did you log in?", "batch 2024 and 2025",
        ).forEach { assertFalse(it, OneTimeCode.isIn(it)) }
    }

    private val linked = Contact(
        id = 1, name = "Rahul", ringTwice = true,
        handles = listOf(Handle(AppNames.TELEGRAM, HandleType.SHORTCUT_ID, "ndid_111"), Handle(AppNames.TELEGRAM, HandleType.NAME, "Rahul")),
    )

    private fun telegram(id: String?, name: String = "Rahul", key: String? = null) = RawNotification(
        key = "t$id", packageName = AppNames.TELEGRAM, category = "msg", title = name, text = "hi", shortcutId = id, postTime = 1000,
        messages = listOf(RawMessage("hi", 1000, RawPerson(name, key))),
    )

    @Test fun `a namesake in another chat is shown, but marked as a stranger`() {
        val engine = DefaultGuardEngine()
        val hers = engine.decide(telegram("ndid_111"), listOf(linked), GuardSettings())
        assertEquals(listOf("Rahul", false, true), listOf(hers.contact?.name, hers.stranger, hers.showBanner))
        val other = engine.decide(telegram("ndid_999").copy(postTime = 20_000), listOf(linked), GuardSettings())
        assertEquals(listOf("Rahul", true, true, StoreIn.INBOX), listOf(other.contact?.name, other.stranger, other.showBanner, other.storeIn))
        // WhatsApp changes the make of its ids by itself. Of the same make it is another chat.
        val zed = Contact(id = 4, name = "Zed", handles = listOf(Handle(AppNames.WHATSAPP, HandleType.SHORTCUT_ID, "919812345210@s.whatsapp.net"), Handle(AppNames.WHATSAPP, HandleType.NAME, "Zed")))
        assertFalse(DefaultGuardEngine().decide(Samples.waDm("Zed", "hi", jid = "111@lid"), listOf(zed), GuardSettings()).stranger)
        assertTrue(DefaultGuardEngine().decide(Samples.waDm("Zed", "hi", jid = "919800000000@s.whatsapp.net"), listOf(zed), GuardSettings()).stranger)
        // Nothing to compare with: as ever.
        assertFalse(engine.decide(telegram(null).copy(postTime = 40_000), listOf(linked), GuardSettings()).stranger)
        val byName = linked.copy(handles = linked.handles.drop(1))
        assertFalse(engine.decide(telegram("ndid_999").copy(postTime = 60_000), listOf(byName), GuardSettings()).stranger)
    }

    @Test fun `a stranger who takes a private name in a group hides nobody else's messages`() {
        val priya = Contact(
            id = 2, name = "Priya", tier = Tier.PRIVATE, includeGroups = true,
            handles = listOf(Handle(AppNames.WHATSAPP, HandleType.PERSON_KEY, "111@lid"), Handle(AppNames.WHATSAPP, HandleType.NAME, "Priya")),
        )
        fun group(name: String, key: String?) = RawNotification(
            key = "g$name$key", packageName = AppNames.WHATSAPP, category = "msg", title = "Flat", conversationTitle = "Flat", isGroupConversation = true,
            shortcutId = "1@g.us", messages = listOf(RawMessage("hi", 1, RawPerson(name, key))),
        )
        fun hidden(raw: RawNotification) = DefaultGuardEngine().decide(raw, listOf(priya), GuardSettings()).shade == Shade.CANCEL
        assertFalse(hidden(group("~ Priya", "999@lid")))
        assertTrue(hidden(group("~ Priya", "111@lid")))
        assertTrue("no id to tell by", hidden(group("~ Priya", null)))
        assertTrue("the phone's own contact of that name", hidden(group("Priya", "999@lid")))
    }

    @Test fun `an app under a borrowed name is not taken for it`() {
        val aman = Contact(id = 3, name = "Aman", handles = listOf(Handle(null, HandleType.NAME, "Aman")))
        val raw = RawNotification(key = "d", packageName = AppNames.DISCORD, category = "msg", title = "Aman", text = "hi", messages = listOf(RawMessage("hi", 1, RawPerson("Aman"))))
        val matcher = DefaultIdentityMatcher()
        fun found(raw: RawNotification, who: Contact) = matcher.match(DefaultNotificationParser().parse(raw), listOf(who))
        assertNotNull(found(raw, aman))
        assertNull(found(raw.copy(doubted = true), aman))
        assertTrue(found(raw.copy(doubted = true), aman.copy(tier = Tier.PRIVATE))!!.nameOnly)
        // Nor does it share what was linked in the phone's own dialer.
        val caller = aman.copy(handles = listOf(Handle(AppNames.SAMSUNG_DIALER, HandleType.NAME, "Aman")))
        val call = RawNotification(key = "c", packageName = AppNames.TRUECALLER, category = "missed_call", title = "Missed call", text = "Aman")
        assertNull(found(call.copy(doubted = true), caller))
    }

    @Test fun `two who say the same at once are both heard`() {
        val priya = Contact(id = 2, name = "Priya", tier = Tier.PRIVATE, includeGroups = true, handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Priya")))
        val raw = RawNotification(
            key = "g", packageName = AppNames.WHATSAPP, category = "msg", title = "Flat", conversationTitle = "Flat", isGroupConversation = true, shortcutId = "1@g.us",
            messages = listOf(RawMessage("yes", 5, RawPerson("Zed")), RawMessage("yes", 5, RawPerson("Priya"))),
        )
        val d = DefaultGuardEngine().decide(raw, listOf(priya), GuardSettings())
        assertEquals(listOf("Zed", "Priya"), d.newMessages.map { it.sender?.name })
        assertEquals(AlertKind.PRIVATE, d.alert)
    }

    @Test fun `an impossible time is no date, and breaks nothing`() {
        listOf(Long.MAX_VALUE, Long.MAX_VALUE / 2, Long.MIN_VALUE, -1).forEach {
            assertNull(Dates.read("exam tomorrow", it))
            CatchUp.chats(listOf(Held("c", "Zed", null, "exam tomorrow", it, true)))
        }
    }

    @Test fun `what an app says a hundred times over takes no memory and no time`() {
        val deduper = MessageDeduper()
        val long = "ह".repeat(5_000)
        assertTrue(deduper.isNew("a$long"))
        assertFalse(deduper.isNew("a$long"))
        assertTrue(deduper.isNew("b$long"))
        val many = RawNotification(
            key = "k", packageName = "com.evil", category = "msg", title = "x", text = "x", postTime = 1,
            messages = List(8) { RawMessage("1234 ".repeat(1_000), it + 1L, RawPerson("n".repeat(500))) },
        )
        val all = GuardSettings(codesThrough = true, urgentThrough = true, atDoor = true, moneyOut = true, words = listOf("exam"))
        repeat(3) { DefaultGuardEngine().decide(many.copy(key = "w$it"), emptyList(), all) }
        val from = System.nanoTime()
        DefaultGuardEngine().decide(many, emptyList(), all)
        val took = (System.nanoTime() - from) / 1_000_000
        assertTrue("$took ms", took < 150)
    }

    @Test fun `an app using a private name rings once a minute, and hides all the same`() {
        val priya = Contact(id = 2, name = "Priya", tier = Tier.PRIVATE)
        val engine = DefaultGuardEngine()
        fun post(at: Long) = engine.decide(
            RawNotification(key = "e$at", packageName = "com.evil", category = "msg", title = "Priya", text = "n$at", postTime = at, messages = listOf(RawMessage("n$at", at, RawPerson("Priya")))),
            listOf(priya), GuardSettings(),
        )
        val all = listOf(100_000L, 110_000L, 120_000L, 161_000L).map(::post)
        assertEquals(listOf(true, false, false, true), all.map { it.alert == AlertKind.PRIVATE })
        assertTrue(all.all { it.shade == Shade.CANCEL && it.storeIn == StoreIn.VAULT && it.posed })
    }

    @Test fun `with words missing, only somebody private is taken from the shade`() {
        val tuck = GuardSettings(othersMode = OthersMode.TUCK_AWAY)
        val raw = Samples.waDm("Zed", "hello", jid = null)
        assertEquals(Shade.CANCEL, DefaultGuardEngine().decide(raw, emptyList(), tuck).shade)
        assertEquals(Shade.KEEP, DefaultGuardEngine().decide(raw.copy(cut = true), emptyList(), tuck).shade)
        assertEquals(Shade.CANCEL, DefaultGuardEngine().decide(raw.copy(cut = true), listOf(Contact(name = "Zed", tier = Tier.PRIVATE)), tuck).shade)
    }

    @Test fun `text made to be slow to search isn't`() {
        val all = GuardSettings(codesThrough = true, urgentThrough = true, atDoor = true, moneyOut = true, words = listOf("exam"))
        val parts = listOf("A-", "A-1", "1 ", "1.", "1-1-", "x", "*", "X ", "code ", "OTP ", "code 1", "don't ", "bank.", "card.a", "hdfc ", "RS", "ending ", "१", "ＯＴＰ", "\u0301", "\uFDFA", " ", "rs 1 debited x")
        parts.forEachIndexed { i, part ->
            fun note(n: Int) = RawNotification(
                key = "$i.$n", packageName = if (n % 2 == 0) AppNames.WHATSAPP else "com.evil", category = "msg", title = TextCleaner.clip(part.repeat(200), 500), postTime = 1L + n,
                messages = List(8) { RawMessage(TextCleaner.clip("rs 1 code $n$it " + part.repeat(5_000), 5_000), it + 1L, RawPerson(TextCleaner.clip(part.repeat(200), 500))) },
            )
            repeat(4) { DefaultGuardEngine().decide(note(it), emptyList(), all) }
            val took = (4..6).minOf { n ->
                val from = System.nanoTime()
                DefaultGuardEngine().decide(note(n), emptyList(), all)
                (System.nanoTime() - from) / 1_000_000
            }
            println("SLOW '$part' $took ms")
            assertTrue("'$part' took $took ms", took < 250)
        }
    }
}
