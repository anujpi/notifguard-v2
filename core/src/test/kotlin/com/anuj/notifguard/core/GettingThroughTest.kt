package com.anuj.notifguard.core

import com.anuj.notifguard.core.Samples.everyone
import com.anuj.notifguard.core.Samples.her
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GettingThroughTest {
    private val engine = DefaultGuardEngine()
    private val urgent = GuardSettings(urgentThrough = true)
    private val codes = GuardSettings(codesThrough = true)
    private val tucked = OthersMode.TUCK_AWAY
    private val minute = 60_000L

    private fun decide(raw: RawNotification, settings: GuardSettings, contacts: List<Contact> = everyone, replay: Boolean = false) =
        engine.decide(raw, contacts, settings, replay = replay)

    private fun dm(text: String, at: Long, name: String = "Zed") = Samples.waDm(name, text, at, "911111111111@s.whatsapp.net")

    private fun heard(d: Decision, reason: String) {
        assertEquals(reason, d.reason)
        assertEquals(listOf(AlertKind.DEFAULT, Shade.KEEP, false), listOf(d.alert, d.shade, d.showBanner))
        assertNull(d.contact)
    }

    private fun quiet(d: Decision) = assertEquals(d.reason, AlertKind.NONE, d.alert)

    @Test
    fun `everything is off until switched on`() {
        val off = GuardSettings(othersMode = tucked)
        repeat(4) { quiet(decide(dm("otp 123456 $it", it * 1000L), off)) }
        // Not asked to ping, but a code is never kept, so it is not tucked away either.
        assertEquals("silenced", decide(dm("otp 654321", 9000), off).reason)
    }

    // Several tries

    @Test
    fun `the third message within five minutes pings once`() {
        val settings = urgent.copy(othersMode = tucked)
        assertEquals("tucked", decide(dm("a", 1000), settings).reason)
        quiet(decide(dm("b", 2000), settings))
        val third = decide(dm("c", 3000), settings)
        heard(third, "through-urgent")
        assertEquals(StoreIn.QUIET, third.storeIn)
        // Not again for a while, and what follows stays with it in the shade.
        val next = decide(dm("d", 4000), settings)
        quiet(next)
        assertEquals(Shade.KEEP, next.shade)
        quiet(decide(dm("e", 5000), settings))
        quiet(decide(dm("f", 6000), settings))
        val late = 3000 + 15 * minute
        quiet(decide(dm("g", late), settings))
        quiet(decide(dm("h", late + 1000), settings))
        heard(decide(dm("i", late + 2000), settings), "through-urgent")
    }

    @Test
    fun `slow messages, reposts and groups do not count`() {
        quiet(decide(dm("a", 0), urgent))
        quiet(decide(dm("b", 3 * minute), urgent))
        quiet(decide(dm("c", 7 * minute), urgent))
        quiet(decide(dm("c", 7 * minute), urgent))
        repeat(5) { quiet(decide(Samples.waGroup("Trek", "Zed", "x$it", 20 * minute + it), urgent)) }
    }

    @Test
    fun `old messages sent again with new ones are counted once`() {
        val one = dm("a", 1000)
        quiet(decide(one, urgent))
        val two = one.copy(messages = one.messages + Samples.msg("Zed", "b", 2000), postTime = 2000)
        quiet(decide(two, urgent))
        quiet(decide(two.copy(postTime = 2500), urgent))
        heard(decide(two.copy(messages = two.messages + Samples.msg("Zed", "c", 3000), postTime = 3000), urgent), "through-urgent")
    }

    @Test
    fun `a second missed call within ten minutes pings`() {
        val call = Samples.missedCall("+91 91111 11111")
        quiet(decide(call, urgent))
        // The dialer posting the same call again.
        quiet(decide(call.copy(postTime = call.postTime + 5000), urgent))
        heard(decide(call.copy(postTime = call.postTime + 2 * minute), urgent), "through-urgent")
    }

    @Test
    fun `a dialer that counts the calls itself is believed`() {
        heard(decide(Samples.missedCall("Zed", title = "2 missed calls"), urgent), "through-urgent")
        quiet(decide(Samples.missedCall("Yan", title = "Missed call").copy(postTime = 1), urgent))
        quiet(decide(Samples.missedCall("Xi", title = "Missed call").copy(postTime = 11 * minute), urgent))
    }

    @Test
    fun `muted chats, the guard off and replay stay quiet`() {
        repeat(4) { quiet(decide(dm("m$it", it * 100L).copy(importance = 2), urgent)) }
        repeat(4) { quiet(decide(dm("o$it", it * 100L, "Yan"), urgent.copy(guardOn = false))) }
        repeat(4) { quiet(decide(dm("r$it", it * 100L, "Xi"), urgent, replay = true)) }
    }

    // One-time codes

    @Test
    fun `a code from a text message or any app pings and stays`() {
        val settings = codes.copy(othersMode = tucked)
        val sms = Samples.waDm("VK-BANK", "482913 is your OTP", jid = null).copy(packageName = AppNames.GOOGLE_MESSAGES)
        heard(decide(sms, settings.with(AppNames.GOOGLE_MESSAGES, AppWay.QUIET)), "through-code")
        val app = Samples.app(title = "Login", text = "Your verification code is 5521")
        val first = decide(app, settings)
        heard(first, "through-code")
        val again = decide(app.copy(postTime = app.postTime + 5000), settings)
        quiet(again)
        assertEquals(Shade.KEEP, again.shade)
        assertEquals("tucked", decide(Samples.app(title = "Sale", text = "Rs 4999 only"), settings).reason)
    }

    @Test
    fun `a code that got through is left in the shade by a later look`() {
        val settings = codes.copy(othersMode = tucked)
        val app = Samples.app(title = "Login", text = "OTP 5521")
        decide(app, settings)
        assertEquals(Shade.KEEP, decide(app, settings, replay = true).shade)
        assertEquals(Shade.CANCEL, decide(Samples.app("com.other.app", "x", "y"), settings, replay = true).shade)
    }

    @Test
    fun `words held back by Android are never taken away or stored`() {
        val hidden = Samples.app(title = "MyBank", text = "Sensitive notification content hidden").copy(hidden = true)
        val d = decide(hidden, GuardSettings(othersMode = tucked))
        assertEquals(listOf(Shade.KEEP, AlertKind.NONE, StoreIn.NONE), listOf(d.shade, d.alert, d.storeIn))
        val chat = dm("Sensitive notification content hidden", 5).copy(hidden = true)
        val c = decide(chat, GuardSettings(othersMode = tucked))
        assertEquals(listOf(Shade.KEEP, StoreIn.NONE), listOf(c.shade, c.storeIn))
        heard(decide(hidden.copy(postTime = 99_000), codes.copy(othersMode = tucked)), "through-code")
    }

    @Test
    fun `a summary with hidden words is not tucked away`() {
        val summary = Samples.waSummary(text = "Sensitive notification content hidden").copy(hidden = true)
        assertEquals(Shade.KEEP, decide(summary, GuardSettings(othersMode = tucked)).shade)
    }

    @Test
    fun `a picked person's hidden words are not stored, and a private one is still hidden`() {
        val picked = decide(Samples.waDm(text = "x").copy(hidden = true), GuardSettings())
        assertEquals(listOf(AlertKind.PICKED, StoreIn.NONE, Shade.KEEP), listOf(picked.alert, picked.storeIn, picked.shade))
        val private = decide(Samples.waDm("Priya ❤️", "y", jid = null).copy(hidden = true), GuardSettings())
        assertEquals(listOf(Shade.CANCEL, StoreIn.VAULT), listOf(private.shade, private.storeIn))
    }

    @Test
    fun `private people never get through this way`() {
        val all = GuardSettings(urgentThrough = true, codesThrough = true)
        repeat(3) {
            quiet(decide(Samples.waGroup("Trek", "Priya ❤️", "otp 123456 $it", 10L + it), all, listOf(her)))
            val direct = decide(Samples.waDm("Priya ❤️", "otp 123456 $it", 100L + it, null), all)
            assertEquals("private-direct", direct.reason)
            assertEquals(StoreIn.VAULT, direct.storeIn)
        }
    }

    @Test
    fun `whoever is switched off, for good, for a while or for the night, gets nothing through`() {
        val all = GuardSettings(urgentThrough = true, codesThrough = true)
        val zed = Contact(id = 40, name = "Zed", enabled = false)
        listOf(zed, zed.copy(backAt = Long.MAX_VALUE), zed.copy(tier = Tier.PRIVATE)).forEach { off ->
            repeat(3) { quiet(decide(dm("otp 123456 $it", it * 1000L), all, listOf(off))) }
            quiet(decide(dm("Sensitive notification content hidden", 9000).copy(hidden = true), all, listOf(off)))
        }
    }

    @Test
    fun `a picked group off for a while keeps its part in the inbox without a sound`() {
        val contacts = listOf(her.copy(includeGroups = true), Samples.gang.copy(enabled = false, backAt = Long.MAX_VALUE))
        val aside = decide(gang("Priya ❤️" to "two", "Zed" to "one", at = 1000), GuardSettings(), contacts).aside!!
        assertEquals(listOf(AlertKind.NONE, false, StoreIn.INBOX), listOf(aside.alert, aside.showBanner, aside.storeIn))
    }

    // A picked group with somebody private in it

    private val inside = listOf(her.copy(includeGroups = true), Samples.gang)
    private fun gang(vararg lines: Pair<String, String>, at: Long) = Samples.waGroup(sender = lines.last().first, text = lines.last().second, time = at)
        .copy(messages = lines.mapIndexed { i, (who, what) -> Samples.msg(who, what, 1000L + i) })

    @Test
    fun `somebody else writing after her still reaches him through the group`() {
        val hers = "Priya ❤️" to "secret"
        decide(gang(hers, at = 1000), GuardSettings(), inside)
        val d = decide(gang(hers, "Zed" to "lab at 3", at = 2000), GuardSettings(), inside)
        assertEquals(listOf(Shade.CANCEL, AlertKind.NONE, StoreIn.NONE), listOf(d.shade, d.alert, d.storeIn))
        val aside = d.aside!!
        assertEquals(listOf(AlertKind.PICKED, true, StoreIn.INBOX), listOf(aside.alert, aside.showBanner, aside.storeIn))
        assertEquals(Samples.gang, aside.contact)
        assertEquals(listOf("lab at 3"), aside.newMessages.map { it.text })
        assertEquals("Zed", aside.parsed.sender?.name)
        val raw = aside.parsed.raw.toString()
        assertEquals(raw, false, "Priya" in raw || "secret" in raw)
    }

    @Test
    fun `one post holding both is split`() {
        val d = decide(gang("Zed" to "one", "Priya ❤️" to "two", at = 1000), GuardSettings(), inside)
        assertEquals(listOf(AlertKind.PRIVATE, StoreIn.VAULT), listOf(d.alert, d.storeIn))
        assertEquals(listOf("two"), d.newMessages.map { it.text })
        assertEquals(listOf("one"), d.aside!!.newMessages.map { it.text })
    }

    @Test
    fun `a group that is not picked keeps everything with her`() {
        val d = decide(gang("Priya ❤️" to "two", "Zed" to "one", at = 1000), GuardSettings(), listOf(her.copy(includeGroups = true)))
        assertNull(d.aside)
        assertEquals(2, d.newMessages.size)
    }

    @Test
    fun `the group's part does not ping with the guard off or on replay`() {
        val post = gang("Priya ❤️" to "two", "Zed" to "one", at = 1000)
        val off = decide(post, GuardSettings(guardOn = false), inside).aside!!
        assertEquals(listOf(AlertKind.NONE, false, StoreIn.INBOX), listOf(off.alert, off.showBanner, off.storeIn))
        assertEquals(AlertKind.NONE, DefaultGuardEngine().decide(post, inside, GuardSettings(), replay = true).aside!!.alert)
    }
}
