package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NeverReadTest {
    private val sms = AppNames.GOOGLE_MESSAGES
    private val bank = "com.snapwork.hdfc"

    @Test fun `business senders and bank apps are never read`() {
        listOf("VM-HDFCBK", "AD-ICICIB-S", "JK-650001-T", "BZ-SBIINB-G", "\u200EVM-HDFCBK\u200F", "56161", "123",
            "vm-hdfcbk", "Vm-HDFCBK", "VM–HDFCBK", "VM-HDFCBK (2)", "VM-HDFCBK-X", "HDFCBK", "HDFCBK-S", "VMHDFCBK", "HDFC Bank", "+91 56161", "1600 123 4567").forEach {
            assertTrue(it, NeverRead.holds(sms, it, emptyList()))
        }
        listOf("VM-HDFCBK-P", "MOM", "Jo-Anne", "Bob Mobile", "Neha Kotak", "+91 98765 43210", "12", "123456789", null).forEach {
            assertFalse("$it", NeverRead.holds(sms, it, emptyList()))
        }
        assertTrue(NeverRead.holds(bank, null, emptyList()))
        assertFalse(NeverRead.holds(AppNames.WHATSAPP, "VM-HDFCBK", emptyList()))
        assertFalse(NeverRead.holds(AppNames.GMAIL, "56161", emptyList()))
    }

    @Test fun `mail from a bank is never read, whatever it says`() {
        listOf(
            "HDFC Bank InstaAlerts", "ICICI Bank", "SBI", "State Bank of India", "Kotak Mahindra Bank", "Axis Bank Alerts", "alerts@hdfcbank.net",
            "Alerts <noreply@axisbank.com>", "donotreply.sbiatm@sbi.co.in", "CRED", "protect@cred.club", "Paytm", "Google Pay", "HDFCBank", "ICICIBank Alerts", "AxisBank", "HDFC_Bank", "HSBC", "Citi Alerts", "Standard Chartered", "Kotak", "credit_cards@icicibank.com",
        ).forEach { mail -> AppNames.mail.forEach { assertTrue("$mail in $it", NeverRead.holds(it, mail, emptyList())) } }
        listOf("Aman", "College Office", "Banksy Prints", "Cred Sharma", "Priya Kotakian", "Neha Kotak", "CSE Question Bank", "Blood Bank NSS", "aman.sbi@gmail.com", "Swiggy", null).forEach {
            assertFalse("$it", NeverRead.holds(AppNames.GMAIL, it, emptyList()))
        }
        val linked = listOf(Contact(name = "x", handles = listOf(Handle(AppNames.GMAIL, HandleType.NAME, "ICICI Bank"))))
        assertFalse(NeverRead.holds(AppNames.GMAIL, "ICICI Bank", linked))
        assertFalse(NeverRead.holds(AppNames.WHATSAPP, "ICICI Bank", emptyList()))
    }

    @Test fun `a code in a mail's subject, or a bank among several mails, is not kept`() {
        val quiet = GuardSettings(othersMode = OthersMode.TUCK_AWAY, appModes = mapOf(AppNames.GMAIL to OthersMode.TUCK_AWAY))
        listOf(
            Samples.app(AppNames.GMAIL, "Some Shop", "482913 is your verification code", "email").copy(bigText = "482913 is your verification code\nHello"),
            Samples.app(AppNames.GMAIL, "3 new messages", "", "email").copy(textLines = listOf("Aman Notes", "HDFC Bank Your statement is ready")),
        ).forEach { mail ->
            val d = engine.decide(mail, emptyList(), quiet, emptyList(), false)
            assertEquals(StoreIn.NONE, d.storeIn)
            assertEquals(Shade.KEEP, d.shade)
            assertTrue(NeverKeep.isIn(mail))
        }
    }

    @Test fun `somebody linked under that very app and sender is read as ever`() {
        fun who(pkg: String?, value: String, tier: Tier = Tier.PICKED) =
            listOf(Contact(name = "x", tier = tier, enabled = false, handles = listOf(Handle(pkg, HandleType.NAME, value))))
        assertFalse(NeverRead.holds(sms, "VM-HDFCBK", who(sms, "vm-hdfcbk")))
        assertFalse(NeverRead.holds(sms, "56161", who(sms, "56161", Tier.PRIVATE)))
        assertTrue(NeverRead.holds(sms, "VM-HDFCBK", who(AppNames.SAMSUNG_MESSAGES, "VM-HDFCBK")))
        assertFalse(NeverRead.holds(sms, "VM-HDFCBK", who(null, "VM-HDFCBK")))
        assertTrue(NeverRead.holds(sms, "VM-HDFCBK", who(sms, "AD-OTHER")))
        assertFalse(NeverRead.holds(bank, null, who(bank, "anything")))
        assertTrue(NeverRead.holds(bank, null, who(sms, "anything")))
    }

    @Test fun `codes are held anywhere, bank wording anywhere but a chat`() {
        val debit = "Rs.500 debited from A/c XX1234"
        listOf(AppNames.WHATSAPP, sms, AppNames.GMAIL, "com.some.bank").forEach { assertTrue(it, NeverKeep.holds("Your OTP is 482913", it)) }
        listOf(sms, AppNames.GMAIL, "com.some.bank").forEach { assertTrue(it, NeverKeep.holds(debit, it)) }
        assertTrue(NeverKeep.holds("INR 900 credited. Avl bal INR 4000", sms))
        assertTrue("as only a bank writes it", NeverKeep.holds(debit, AppNames.WHATSAPP))
        assertTrue(NeverKeep.holds(debit, AppNames.WHATSAPP, "HDFC Bank"))
        assertTrue(NeverKeep.holds("Your NetBanking password was reset to Zz77qq", AppNames.WHATSAPP, "HDFC Bank"))
        assertFalse(NeverKeep.holds("did you eat?", AppNames.WHATSAPP, "Ramesh Paytm"))
        assertFalse(NeverKeep.holds("Rs 500 credited for the trip, my balance is low", AppNames.WHATSAPP, "Zed"))
        assertFalse(NeverKeep.holds("Pay Rs 200 at the gate", sms))
        assertFalse(NeverKeep.holds("Your balance of work is due", sms))
    }

    @Test fun `a stripped one has no word left`() {
        val raw = Samples.app(title = "Login", text = "OTP 5521").copy(extras = mapOf("a" to "OTP 5521"), selfName = "Me")
        assertTrue(NeverKeep.isIn(raw))
        val safe = NeverKeep.strip(raw)
        assertFalse(safe.toString(), listOf("OTP", "5521", "Login", "Me,").any { it in safe.toString() })
        val told = NeverKeep.strip(raw.copy(key = "0|a|1|otp-5521|1", tag = "otp-5521", shortcutId = "otp-5521", channelId = "otp-5521", groupKey = "otp-5521"))
        assertFalse(told.toString(), "5521" in told.toString())
    }

    private val engine = DefaultGuardEngine()
    private val tuck = GuardSettings(othersMode = OthersMode.TUCK_AWAY, appModes = mapOf(sms to OthersMode.TUCK_AWAY))

    private fun sms(from: String, text: String, at: Long = 1000) = RawNotification(
        key = "0|$sms|1|$from|1", packageName = sms, category = "msg", title = from, text = text, postTime = at,
    )

    @Test fun `from nobody picked it is neither kept nor taken out, on a repost too`() {
        val debit = sms("HDFC Bank", "Rs.500 debited from A/c XX1234")
        listOf(debit, debit.copy(postTime = 2000)).forEach {
            val d = engine.decide(it, emptyList(), tuck)
            assertEquals(listOf(Shade.KEEP, StoreIn.NONE, 0), listOf(d.shade, d.storeIn, d.newMessages.size))
        }
        val code = engine.decide(Samples.waDm("Zed", "your OTP is 482913", jid = null), emptyList(), tuck)
        assertEquals(listOf(Shade.KEEP, StoreIn.NONE), listOf(code.shade, code.storeIn))
        val plain = engine.decide(sms("Zed", "our branch is closed on Sunday"), emptyList(), tuck)
        assertEquals(listOf(Shade.CANCEL, StoreIn.QUIET), listOf(plain.shade, plain.storeIn))
    }

    @Test fun `a summary line holding one is not tucked away`() {
        val summary = RawNotification(
            key = "s", packageName = sms, title = "Messages", text = "2 new messages", groupKey = "g", isGroupSummary = true,
            textLines = listOf("HDFC Bank Rs.500 debited from A/c XX1234"),
        )
        assertEquals(Shade.KEEP, engine.decide(summary, emptyList(), tuck).shade)
        assertEquals(Shade.CANCEL, engine.decide(summary.copy(textLines = listOf("Zed lunch?")), emptyList(), tuck).shade)
    }

    @Test fun `codes and words still ping, without being kept`() {
        val code = engine.decide(Samples.waDm("Zed", "your OTP is 482913", jid = null), emptyList(), GuardSettings(codesThrough = true))
        assertEquals(listOf(AlertKind.DEFAULT, StoreIn.NONE), listOf(code.alert, code.storeIn))
        val word = engine.decide(
            Samples.waDm("Zed", "exam portal OTP 482913", 5000, jid = null), emptyList(), tuck.copy(words = listOf("exam")),
        )
        assertEquals(listOf("word", AlertKind.DEFAULT, Shade.KEEP, StoreIn.NONE, 0), listOf(word.reason, word.alert, word.shade, word.storeIn, word.newMessages.size))
    }

    @Test fun `what a picked or private person sends is kept`() {
        listOf(Tier.PICKED to StoreIn.INBOX, Tier.PRIVATE to StoreIn.VAULT).forEach { (tier, box) ->
            val zed = Contact(id = 1, name = "Zed", tier = tier, handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Zed")))
            val d = DefaultGuardEngine().decide(Samples.waDm("Zed", "your OTP is 482913", jid = null), listOf(zed), tuck)
            assertEquals(listOf(box, 1), listOf(d.storeIn, d.newMessages.size))
        }
    }

    @Test fun `somebody he added comes before the list of banks`() {
        val neha = Contact(name = "Neha Kotak Bank", tier = Tier.PRIVATE, handles = listOf(Handle(null, HandleType.PHONE, "+91 98765 43210")))
        assertTrue(NeverRead.holds(AppNames.GMAIL, neha.name, emptyList()))
        assertFalse(NeverRead.holds(AppNames.GMAIL, neha.name, listOf(neha)))
        assertFalse(NeverRead.holds(AppNames.GMAIL, "Neha Kotak Bank <neha@gmail.com>", listOf(neha)))
        assertFalse(NeverRead.holds(sms, "143", listOf(Contact(name = "143", tier = Tier.PRIVATE))))
        assertTrue(NeverRead.holds(sms, "143", listOf(neha)))
    }

    @Test fun `a phone's own SMS app counts, known or not, and so does Truecaller`() {
        assertTrue(NeverRead.holds(AppNames.TRUECALLER, "VM-HDFCBK", emptyList()))
        assertTrue(NeverRead.holds("com.some.sms", "VM-HDFCBK", emptyList(), sms = true))
        assertFalse(NeverRead.holds("com.some.sms", "VM-HDFCBK", emptyList()))
    }

    @Test fun `a code in a message after the words for it is held with them`() {
        fun chat(vararg said: Pair<String, String>) = Samples.waDm("Zed", "x", jid = null).copy(
            text = said.last().second, messages = said.mapIndexed { i, (who, text) -> RawMessage(text, 1000L + i, RawPerson(who)) },
        )
        val split = engine.decide(chat("Zed" to "Your OTP is", "Zed" to "774411", "Zed" to "lunch?"), emptyList(), tuck)
        assertEquals(listOf("lunch?"), split.newMessages.map { it.text })
        assertEquals(Shade.KEEP, split.shade)
    }

    @Test fun `in a group he didn't pick, a picked person's presence keeps nobody else's code`() {
        val zed = Contact(id = 1, name = "Zed", handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Zed")))
        val group = Samples.waDm("Zed", "ok", jid = null).copy(
            shortcutId = "1@g.us", isGroupConversation = true, conversationTitle = "Flat", title = "Flat",
            messages = listOf(RawMessage("OTP 482913", 1, RawPerson("Ravi")), RawMessage("OTP 551199", 2, RawPerson("Zed")), RawMessage("ok", 3, RawPerson("Zed"))),
        )
        assertEquals(listOf("OTP 551199", "ok"), DefaultGuardEngine().decide(group, listOf(zed), tuck).newMessages.map { it.text })
    }
}
