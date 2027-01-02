package com.anuj.notifguard.core

import com.anuj.notifguard.core.Samples.everyone
import com.anuj.notifguard.core.Samples.gang
import com.anuj.notifguard.core.Samples.her
import com.anuj.notifguard.core.Samples.rahul
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DefaultGuardEngineTest {
    private var engine = DefaultGuardEngine()
    private val on = GuardSettings()
    private val off = GuardSettings(guardOn = false)
    private val tuck = GuardSettings(othersMode = OthersMode.TUCK_AWAY)

    private fun decide(
        raw: RawNotification,
        settings: GuardSettings = on,
        contacts: List<Contact> = everyone,
        active: List<RawNotification> = emptyList(),
        replay: Boolean = false,
    ) = engine.decide(raw, contacts, settings, active, replay)

    private fun check(d: Decision, shade: Shade, alert: AlertKind, banner: Boolean, store: StoreIn) =
        assertEquals(d.reason, listOf(shade, alert, banner, store), listOf(d.shade, d.alert, d.showBanner, d.storeIn))

    private fun keptQuietly(d: Decision, store: StoreIn = StoreIn.NONE) =
        check(d, Shade.KEEP, AlertKind.NONE, false, store)

    private fun hidden(d: Decision, alert: AlertKind = AlertKind.PRIVATE) =
        check(d, Shade.CANCEL, alert, alert == AlertKind.PRIVATE, StoreIn.VAULT)

    // Picked

    @Test
    fun `picked direct message pings, shows a banner and is stored`() {
        val d = decide(Samples.waDm())
        check(d, Shade.KEEP, AlertKind.PICKED, true, StoreIn.INBOX)
        assertEquals(rahul, d.contact)
        assertEquals("picked-direct", d.reason)
    }

    @Test
    fun `picked group pings`() {
        val d = decide(Samples.waGroup(sender = "Stranger"))
        check(d, Shade.KEEP, AlertKind.PICKED, true, StoreIn.INBOX)
        assertEquals(gang, d.contact)
        assertEquals("College Gang", d.parsed.conversationName)
    }

    @Test
    fun `picked person in another group pings only if asked`() {
        check(decide(Samples.waGroup(group = "Trek")), Shade.KEEP, AlertKind.NONE, false, StoreIn.INBOX)
        engine = DefaultGuardEngine()
        val d = decide(Samples.waGroup(group = "Trek"), contacts = listOf(rahul.copy(includeGroups = true)))
        check(d, Shade.KEEP, AlertKind.PICKED, true, StoreIn.INBOX)
        assertEquals("picked-in-group", d.reason)
    }

    @Test
    fun `picked missed call pings`() {
        check(decide(Samples.missedCall()), Shade.KEEP, AlertKind.PICKED, true, StoreIn.INBOX)
    }

    @Test
    fun `banner settings only change the banner`() {
        check(decide(Samples.waDm(time = 1), on.copy(bannersOn = false)), Shade.KEEP, AlertKind.PICKED, false, StoreIn.INBOX)
        val skip = on.copy(skipBannerWhenAppPopsUp = true)
        check(decide(Samples.waDm(time = 2), skip), Shade.KEEP, AlertKind.PICKED, false, StoreIn.INBOX)
        check(decide(Samples.waDm(time = 3).copy(importance = 3), skip), Shade.KEEP, AlertKind.PICKED, true, StoreIn.INBOX)
    }

    @Test
    fun `guard off leaves picked people to the system`() {
        keptQuietly(decide(Samples.waDm(), off), StoreIn.INBOX)
    }

    // Reposts

    @Test
    fun `whatsapp resending old messages alerts only for the new one`() {
        val first = Samples.waDm(text = "one", time = 1)
        decide(first)
        keptQuietly(decide(first.copy(postTime = 50)))
        val second = first.copy(messages = first.messages + Samples.msg("Rahul", "two", 2), title = "Rahul (2 messages)")
        val d = decide(second)
        check(d, Shade.KEEP, AlertKind.PICKED, true, StoreIn.INBOX)
        assertEquals(listOf("two"), d.newMessages.map { it.text })
    }

    @Test
    fun `plain repost with onlyAlertOnce stays quiet`() {
        val raw = Samples.waPlain("Rahul", "hey").copy(onlyAlertOnce = true)
        decide(raw)
        keptQuietly(decide(raw.copy(postTime = 99_000)))
    }

    @Test
    fun `plain message sent again alerts again`() {
        decide(Samples.waPlain("Rahul", "ok"))
        assertEquals(AlertKind.PICKED, decide(Samples.waPlain("Rahul", "ok").copy(postTime = 99_000)).alert)
    }

    @Test
    fun `replay stores but never alerts`() {
        keptQuietly(decide(Samples.waDm(), replay = true), StoreIn.INBOX)
        keptQuietly(decide(Samples.waDm()))
    }

    // Private

    @Test
    fun `private direct message is cancelled into the vault`() {
        val d = decide(Samples.waDm(name = "Priya ❤️", jid = null))
        hidden(d)
        assertEquals(her, d.contact)
        assertEquals("private-direct", d.reason)
    }

    @Test
    fun `private person is hidden with guard off`() {
        hidden(decide(Samples.waDm(name = "Priya", jid = null), off))
    }

    @Test
    fun `private repost is still cancelled but silent`() {
        val raw = Samples.waDm(name = "Priya", jid = null)
        decide(raw)
        val d = decide(raw)
        check(d, Shade.CANCEL, AlertKind.NONE, false, StoreIn.NONE)
    }

    @Test
    fun `private replay hides and stores without alerting`() {
        hidden(decide(Samples.waDm(name = "Priya", jid = null), replay = true), AlertKind.NONE)
    }

    @Test
    fun `private banner ignores the banner settings`() {
        hidden(decide(Samples.waDm(name = "Priya", jid = null), on.copy(bannersOn = false, skipBannerWhenAppPopsUp = true)))
    }

    @Test
    fun `private missed call and sms`() {
        hidden(decide(Samples.missedCall("+91 90000 11111")))
        hidden(decide(Samples.app(AppNames.SAMSUNG_MESSAGES, "090000 11111", "hi", "msg")))
    }

    @Test
    fun `private person wins even in an allowed app`() {
        hidden(decide(Samples.waDm(name = "Priya", jid = null), on.copy(allowedPackages = setOf(Samples.WA))))
    }

    @Test
    fun `private instagram activity is hidden without a ping`() {
        val d = decide(Samples.igLike())
        hidden(d, AlertKind.NONE)
        assertEquals("private-activity", d.reason)
    }

    @Test
    fun `private speaker in a group is a normal message unless groups too`() {
        keptQuietly(decide(Samples.waGroup(group = "Trek", sender = "Priya")), StoreIn.QUIET)
        engine = DefaultGuardEngine()
        val d = decide(Samples.waGroup(group = "Trek", sender = "Priya"), contacts = listOf(her.copy(includeGroups = true)))
        hidden(d)
        assertEquals("private-group", d.reason)
    }

    @Test
    fun `ringing and ongoing notifications are never cancelled`() {
        listOf(
            Samples.ringing("+91 90000 11111"),
            Samples.waCall("Priya"),
            Samples.waDm(name = "Priya", jid = null).copy(isOngoing = true),
        ).forEach { keptQuietly(decide(it, tuck)) }
    }

    @Test
    fun `an unclearable private message is kept but still announced`() {
        check(
            decide(Samples.waDm(name = "Priya", jid = null).copy(isClearable = false)),
            Shade.KEEP, AlertKind.PRIVATE, true, StoreIn.VAULT,
        )
    }

    // Summaries

    private val herChat = Samples.waDm(name = "Priya", jid = null)
    private val momChat = Samples.waDm(name = "Mom", jid = null)

    @Test
    fun `summary naming the private person is cancelled when no other chat hangs on it`() {
        val summary = Samples.waSummary("Priya: hi", "Priya: you there")
        val d = decide(summary, active = listOf(herChat))
        check(d, Shade.CANCEL, AlertKind.NONE, false, StoreIn.NONE)
    }

    @Test
    fun `summary naming the private person stays while other chats do`() {
        keptQuietly(decide(Samples.waSummary("Priya: hi", "Mom: call me"), active = listOf(herChat, momChat)))
    }

    @Test
    fun `summary mentions are found in every field`() {
        listOf(
            Samples.waSummary("~Priya ❤️: hi"),
            Samples.waSummary("+91 90000 11111: hi"),
            Samples.waSummary(text = "Priya"),
            Samples.waSummary().copy(title = "Priya (2 messages)"),
        ).forEach { assertEquals(it.toString(), Shade.CANCEL, decide(it).shade) }
    }

    @Test
    fun `summary with her group chatter or a longer name is left alone`() {
        keptQuietly(decide(Samples.waSummary("Priya @ Trek: hi")))
        keptQuietly(decide(Samples.waSummary("Priyanka: hi")))
    }

    @Test
    fun `summaries never alert or store`() {
        keptQuietly(decide(Samples.waSummary("Rahul: hi")))
    }

    @Test
    fun `a lone summary with messages is hidden but not one with other children`() {
        val summary = herChat.copy(key = "summary", isGroupSummary = true)
        assertEquals(Shade.CANCEL, decide(summary, active = listOf(herChat)).shade)
        assertEquals(Shade.KEEP, decide(summary, active = listOf(momChat)).shade)
    }

    @Test
    fun `leaking summaries are those with only private children left`() {
        val summary = Samples.waSummary("Priya: hi")
        assertEquals(listOf(summary.key), engine.leakingSummaries(listOf(summary, herChat), everyone))
        assertEquals(emptyList<String>(), engine.leakingSummaries(listOf(summary, momChat), everyone))
        assertEquals(emptyList<String>(), engine.leakingSummaries(listOf(Samples.waSummary("Mom: hi")), everyone))
    }

    // Everyone else

    @Test
    fun `others are kept silently and noted`() {
        val d = decide(Samples.waDm(name = "Aman", jid = null))
        keptQuietly(d, StoreIn.QUIET)
        assertNull(d.contact)
    }

    @Test
    fun `others are tucked away when set`() {
        check(decide(Samples.waDm(name = "Aman", jid = null), tuck), Shade.CANCEL, AlertKind.NONE, false, StoreIn.QUIET)
        check(decide(Samples.app(), tuck), Shade.CANCEL, AlertKind.NONE, false, StoreIn.QUIET)
    }

    @Test
    fun `tucking spares calls, live summaries, picked and allowed`() {
        keptQuietly(decide(Samples.ringing("Aman"), tuck))
        keptQuietly(decide(Samples.waSummary("Aman: hi"), tuck, active = listOf(momChat)))
        keptQuietly(decide(Samples.waSummary("Rahul: hi"), tuck))
        assertEquals(Shade.KEEP, decide(Samples.waDm(), tuck).shade)
        assertEquals(Shade.KEEP, decide(Samples.app(), tuck.copy(allowedPackages = setOf("com.bank.app"))).shade)
        assertEquals(Shade.CANCEL, decide(Samples.waSummary("Aman: hi"), tuck).shade)
    }

    @Test
    fun `one app goes to the box while the rest stay, and who was picked there still comes through`() {
        val insta = on.with(Samples.IG, AppWay.QUIET)
        val stranger = Samples.app(Samples.IG, "someone_else", "hi", "msg")
        assertEquals(Shade.CANCEL, decide(stranger, insta).shade)
        assertEquals(Shade.KEEP, decide(Samples.app(), insta).shade)
        assertEquals(Shade.KEEP, decide(Samples.waDm(name = "Aman", jid = null), insta).shade)
        val picked = decide(Samples.waDm(), on.with(Samples.WA, AppWay.QUIET))
        assertEquals(Shade.KEEP, picked.shade)
        assertEquals("Rahul", picked.contact?.name)
    }

    @Test
    fun `SMS and email stay in the shade when everything else goes to the box, unless moved`() {
        for (app in listOf(AppNames.SAMSUNG_MESSAGES, AppNames.GOOGLE_MESSAGES, AppNames.GMAIL, "com.samsung.android.email.provider")) {
            keptQuietly(decide(Samples.app(app, "College", "Your room is 1", "msg"), tuck), StoreIn.QUIET)
            assertEquals(Shade.CANCEL, decide(Samples.app(app, "College", "Your room is 2", "msg"), tuck.with(app, AppWay.QUIET)).shade)
        }
        assertEquals(Shade.KEEP, decide(Samples.app(), tuck.with("com.bank.app", AppWay.SHADE)).shade)
    }

    @Test
    fun `an app is in one place at a time`() {
        val sound = tuck.with("a", AppWay.QUIET).with("a", AppWay.SOUND)
        assertEquals(AppWay.SOUND, sound.way("a"))
        assertEquals(AppWay.SHADE, sound.with("a", AppWay.SHADE).way("a"))
        assertEquals(AppWay.QUIET, sound.way("b"))
    }

    @Test
    fun `an app put back where it belongs follows the rest again`() {
        val back = on.with("a", AppWay.QUIET).with("a", AppWay.SHADE)
        assertEquals(on, back)
        assertEquals(AppWay.QUIET, back.copy(othersMode = OthersMode.TUCK_AWAY).way("a"))
        assertEquals(on, on.with("a", AppWay.SOUND).without("a"))
        // Moved on its own, it stays when the rest move.
        assertEquals(AppWay.SHADE, tuck.with("a", AppWay.SHADE).way("a"))
        assertEquals(on, on.with(AppNames.GMAIL, AppWay.SOUND).with(AppNames.GMAIL, AppWay.SHADE))
    }

    @Test
    fun `guard off changes nothing for others`() {
        val d = decide(Samples.waDm(name = "Aman", jid = null), off.copy(othersMode = OthersMode.TUCK_AWAY))
        keptQuietly(d)
        assertEquals("guard-off", d.reason)
    }

    @Test
    fun `allowed apps ping once per content`() {
        val allowed = on.copy(allowedPackages = setOf("com.bank.app"))
        val raw = Samples.app()
        assertEquals(AlertKind.DEFAULT, decide(raw, allowed).alert)
        keptQuietly(decide(raw.copy(postTime = raw.postTime + 1000), allowed))
        assertEquals(AlertKind.DEFAULT, decide(raw.copy(text = "debited"), allowed).alert)
    }

    @Test
    fun `progress updates with onlyAlertOnce ping once`() {
        val allowed = on.copy(allowedPackages = setOf("com.bank.app"))
        val raw = Samples.app(text = "10%").copy(onlyAlertOnce = true)
        assertEquals(AlertKind.DEFAULT, decide(raw, allowed).alert)
        keptQuietly(decide(raw.copy(text = "20%", postTime = raw.postTime + 1000), allowed))
    }

    @Test
    fun `quiet channels and guard off do not ping`() {
        val allowed = on.copy(allowedPackages = setOf("com.bank.app"))
        keptQuietly(decide(Samples.app().copy(importance = 2), allowed))
        keptQuietly(decide(Samples.app(text = "x"), allowed.copy(guardOn = false)))
    }

    @Test
    fun `reminders ping unless turned off`() {
        val alarm = Samples.app("com.sec.android.app.clockpackage", "Alarm", "7:00", "alarm")
        assertEquals(AlertKind.DEFAULT, decide(alarm).alert)
        engine = DefaultGuardEngine()
        val d = decide(alarm, on.copy(allowReminders = false))
        keptQuietly(d)
        assertEquals("silenced", d.reason)
    }

    @Test
    fun `same short text pings again later when the app sends no message times`() {
        fun laugh(at: Long) = RawNotification(
            key = "ig|1", packageName = "com.instagram.android", postTime = at, category = "msg",
            onlyAlertOnce = true, title = "Rahul Sharma", text = "haha",
        )
        val contacts = listOf(Contact(id = 1, name = "Rahul Sharma"))
        assertEquals(AlertKind.PICKED, decide(laugh(1_000), contacts = contacts).alert)
        assertEquals(AlertKind.NONE, decide(laugh(2_000), contacts = contacts).alert)
        assertEquals(AlertKind.PICKED, decide(laugh(20 * 60_000), contacts = contacts).alert)
    }
}
