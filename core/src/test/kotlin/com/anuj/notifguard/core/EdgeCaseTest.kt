package com.anuj.notifguard.core

import com.anuj.notifguard.core.Samples.mom
import com.anuj.notifguard.core.Samples.DIALER
import com.anuj.notifguard.core.Samples.IG
import com.anuj.notifguard.core.Samples.WA
import com.anuj.notifguard.core.Samples.everyone
import com.anuj.notifguard.core.Samples.her
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class EdgeCaseTest {
    private val engine = DefaultGuardEngine()
    private val on = GuardSettings()
    private val tuck = GuardSettings(othersMode = OthersMode.TUCK_AWAY)

    private fun decide(raw: RawNotification, contacts: List<Contact> = everyone, settings: GuardSettings = on) =
        engine.decide(raw, contacts, settings)

    private fun assertHidden(raw: RawNotification, contacts: List<Contact> = everyone) {
        val d = decide(raw, contacts)
        assertEquals("$raw -> ${d.reason}", Shade.CANCEL to Tier.PRIVATE, d.shade to d.contact?.tier)
    }

    private fun assertUntouched(raw: RawNotification, contacts: List<Contact> = everyone) {
        val d = decide(raw, contacts)
        assertEquals("$raw -> ${d.reason}", Shade.KEEP, d.shade)
        assertFalse(d.reason, d.contact?.tier == Tier.PRIVATE)
    }

    private fun appTitled(pkg: String, text: String) =
        RawNotification("0|$pkg|1|x|1", pkg, title = AppNames.label(pkg), text = text, postTime = 1000)

    // Activity under the app's own name

    @Test
    fun `vague snapchat and instagram notices still find the person`() {
        assertHidden(appTitled(AppNames.SNAPCHAT, "from Priya"))
        assertHidden(appTitled(AppNames.SNAPCHAT, "New Snap from Priya!"))
        assertHidden(appTitled(AppNames.SNAPCHAT, "Priya is typing..."))
        assertHidden(appTitled(WA, "Priya mentioned you in their status"))
        assertHidden(appTitled(IG, "priya_x wants to send you a message").copy(channelId = "ig_direct_requests"))
        assertHidden(appTitled(IG, "anuj.p: priya_x sent you a message in vanish mode").copy(category = "msg"))
        assertEquals(AlertKind.PICKED, decide(appTitled(AppNames.SNAPCHAT, "from Rahul"), listOf(Contact(1, "Rahul"))).alert)
        assertUntouched(appTitled(AppNames.SNAPCHAT, "from Priya Sharma"))
    }

    // Summaries

    @Test
    fun `summaries that only mention her are left alone`() {
        listOf(
            Samples.waSummary("Mom: did Priya call?"),
            Samples.waSummary("Priya Sharma: hi"),
            Samples.waSummary("Priya's Birthday: Aman: cake"),
            Samples.waSummary("College Gang: Aman: ask priya"),
        ).forEach { assertUntouched(it) }
        assertUntouched(appTitled(IG, "Priya Sharma liked your photo.").copy(category = "social"))
    }

    @Test
    fun `summaries still name her as sender`() {
        assertHidden(Samples.waSummary("Priya (2 messages): hi"))
        assertHidden(Samples.waSummary("Priya @ Trek: hi"), listOf(her.copy(includeGroups = true)))
        assertHidden(Samples.waSummary("Trek: Priya: hi"), listOf(her.copy(includeGroups = true)))
        assertHidden(Samples.waSummary("Priya reacted ❤️ to \"ok\""))
    }

    @Test
    fun `tucking spares a summary naming a picked group after the at sign`() {
        assertEquals("summary", decide(Samples.waSummary("Aman @ College Gang: hi"), settings = tuck).reason)
    }

    @Test
    fun `hindi names are not found inside longer hindi words`() {
        val priya = her.copy(name = "प्रिय", handles = emptyList())
        assertUntouched(Samples.waSummary("प्रिया: hi"), listOf(priya))
        assertHidden(Samples.waSummary("प्रिय: hi"), listOf(priya))
    }

    // Missed calls

    @Test
    fun `missed call shapes`() {
        assertHidden(Samples.missedCall("Priya (2)", title = "Missed calls"))
        assertHidden(Samples.missedCall("Priya", title = "Missed call (3)"))
        assertHidden(Samples.missedCall("Mom, Priya", title = "2 missed calls"))
        assertHidden(Samples.missedCall("Mom and Priya", title = "2 missed calls"))
        assertHidden(
            RawNotification("t", AppNames.TRUECALLER, title = "Missed call from Priya", text = "Airtel", postTime = 1),
        )
        assertUntouched(Samples.missedCall("Priya Sharma", title = "Missed call"))
    }

    private fun hindi(text: String, title: String = "मिस्ड कॉल") = Samples.missedCall(text, title = title)

    @Test
    fun `missed calls in hindi name the caller, not the label`() {
        assertHidden(hindi("Priya"))
        assertHidden(hindi("Priya (2)", "2 मिस्ड कॉल"))
        assertHidden(hindi("Priya, मोबाइल", "छूटी हुई वीडियो कॉल"))
        assertHidden(hindi("Mom और Priya", "2 मिस्ड वॉइस कॉल"))
        val picked = decide(hindi("Mom, मोबाइल"))
        assertEquals(AlertKind.PICKED, picked.alert)
        assertEquals("Mom", picked.parsed.conversationName)
        assertEquals("Mom", picked.parsed.sender?.name)
        assertUntouched(hindi("Priya Sharma"))
    }

    @Test
    fun `missed calls in a language it can't read still find them on either line`() {
        val label = "தவறிய அழைப்பு"
        assertHidden(Samples.missedCall("Priya", title = label))
        assertHidden(Samples.missedCall(label, title = "Priya"))
        assertHidden(Samples.missedCall("Priya (2), கைபேசி", title = label))
        assertEquals(mom, decide(Samples.missedCall("Mom", title = label)).contact)
        // Private wins when both lines name somebody.
        assertHidden(Samples.missedCall("Priya", title = "Mom"))
    }

    @Test
    fun `english missed calls don't try the other line as a caller`() {
        val airtel = Contact(9, "Airtel")
        val raw = RawNotification("t", AppNames.TRUECALLER, title = "Missed call from Zed", text = "Airtel", postTime = 1)
        assertNull(decide(raw, listOf(airtel)).contact)
    }

    @Test
    fun `one caller with and in the name is not split`() {
        assertNull(decide(Samples.missedCall("Rahul and Sons")).contact)
    }

    @Test
    fun `reposted missed call pings once and a later one pings again`() {
        val call = Samples.missedCall()
        assertEquals(AlertKind.PICKED, decide(call).alert)
        assertEquals(AlertKind.NONE, decide(call.copy(postTime = call.postTime + 500)).alert)
        assertEquals(AlertKind.PICKED, decide(call.copy(postTime = call.postTime + 60_000)).alert)
    }

    // Messages

    @Test
    fun `deleting a message does not ping again`() {
        assertEquals(AlertKind.PICKED, decide(Samples.waDm(text = "oops")).alert)
        assertEquals(AlertKind.NONE, decide(Samples.waDm(text = "This message was deleted")).alert)
        assertEquals(AlertKind.PICKED, decide(Samples.waDm(text = "This message was deleted", time = 5000)).alert)
    }

    @Test
    fun `unsaved sender tilde in a group title without conversation title`() {
        val raw = Samples.waGroup(title = "College Gang: ~ Rahul", sender = "~ Rahul").copy(conversationTitle = null)
        assertEquals("College Gang", decide(raw).parsed.conversationName)
    }

    @Test
    fun `private whatsapp handles also cover whatsapp business`() {
        val raw = Samples.waDm(name = "Priya ❤️", jid = null).copy(packageName = AppNames.WHATSAPP_BUSINESS)
        assertHidden(raw)
    }

    @Test
    fun `group and contact lookalikes are not hidden`() {
        assertUntouched(Samples.waGroup(group = "Priya", sender = "Aman"))
        assertUntouched(Samples.waGroup(group = "Priya's Birthday 🎂", sender = "Aman", text = "Priya is here"))
        assertUntouched(Samples.waDm(name = "Priya Sharma", jid = null))
        assertUntouched(Samples.waDm(name = "Mom", text = "Priya called", jid = null))
        assertUntouched(Samples.app("com.phonepe.app", "Paid", "₹50 to Priya"))
    }

    @Test
    fun `debug log scrubs her name from other people's text`() {
        val safe = engine.redactForLog(Samples.waDm(name = "Mom", text = "call Priya", jid = null), everyone)
        assertEquals("call Private", safe.messages.single().text)
        assertEquals("Mom", safe.title)
    }

    @Test
    fun `dialer handles cover truecaller`() {
        val saved = Contact(9, "A", handles = listOf(Handle(DIALER, HandleType.NAME, "Appa")))
        val raw = RawNotification("t", AppNames.TRUECALLER, title = "Missed call from Appa", postTime = 1)
        assertEquals(saved, decide(raw, listOf(saved)).contact)
    }

    @Test
    fun `instagram chat titled with her display name is hidden even if it looks like a group`() {
        val raw = RawNotification(
            key = "ig", packageName = "com.instagram.android", category = "msg", postTime = 1,
            title = "Priya Sharma", text = "priya_x: hey",
        )
        val her = Contact(id = 9, name = "Priya Sharma", tier = Tier.PRIVATE)
        val d = DefaultGuardEngine().decide(raw, listOf(her), GuardSettings())
        assertEquals(Shade.CANCEL, d.shade)
        assertEquals(StoreIn.VAULT, d.storeIn)
        assertEquals(Shade.KEEP, DefaultGuardEngine().decide(raw.copy(isGroupConversation = true), listOf(her), GuardSettings()).shade)
    }
}
