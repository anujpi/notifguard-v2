package com.anuj.notifguard.service

import android.app.Notification
import android.app.Person
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Build
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.Fake
import com.anuj.notifguard.Fake.Line
import com.anuj.notifguard.MainActivity
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.core.RawMessage
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.RawPerson
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.RoomGuardRepository
import com.anuj.notifguard.overlay.Banner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What got past version 1.5.2 before it was released, run through the whole app. */
@RunWith(RobolectricTestRunner::class)
class AttackPipelineTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val evil = "com.evil"
    private val tuck: (GuardSettings) -> GuardSettings =
        { it.copy(debugLogging = true, othersMode = OthersMode.TUCK_AWAY, appModes = mapOf(evil to OthersMode.TUCK_AWAY)) }

    private fun chat(pkg: String, name: String, id: Int, at: Long, texts: List<RawMessage>) = RawNotification(
        key = "0|$pkg|$id", packageName = pkg, id = id, category = "msg", title = name, text = texts.last().text, postTime = at, messages = texts,
    )

    private fun flood(name: String, notes: Int, time: Long, from: Int = 0) = (from until from + notes).map { n ->
        chat(evil, name, n, 1_000_000L + n, List(100) { RawMessage("junk $n $it", time, RawPerson(name)) })
    }

    @Test
    fun `a flood dated far ahead pushes out nobody, and the next message is kept`() {
        val rig = Rig(settings = tuck)
        rig.post(Fake.dm("Zed", "from before"))
        flood("Junk", 15, 253_402_300_799_000).forEach { rig.post(it) }
        assertTrue(rig.post(Fake.dm("Yan", "from after", 999_000)))
        val box = rig.box(Box.QUIET)
        assertEquals(1000, box.size)
        assertEquals(listOf("from after", "from before"), box.filter { it.packageName == AppNames.WHATSAPP }.map { it.text })
        assertTrue("never later than it was posted", box.all { it.time <= 1_001_000 })
    }

    @Test
    fun `a flood of dates doesn't pile up`() {
        val rig = Rig(settings = tuck)
        repeat(6) { n ->
            rig.post(chat(evil, "Junk", n, System.currentTimeMillis(), List(100) { RawMessage("exam tomorrow $n $it", System.currentTimeMillis(), RawPerson("Junk")) }))
        }
        assertEquals(RoomGuardRepository.DATED_CAP, rig.box(Box.QUIET).size)
    }

    @Test
    fun `an impossible time neither stops the saving nor the next message`() {
        val rig = Rig(settings = tuck)
        listOf(Long.MAX_VALUE, Long.MIN_VALUE).forEachIndexed { i, at ->
            rig.post(chat(evil, "Junk", i, 1_000_000L + i, listOf(RawMessage("exam tomorrow $i", at, RawPerson("Junk")))))
        }
        assertTrue(rig.post(Fake.dm("Zed", "real")))
        assertEquals(3, rig.box(Box.QUIET).size)
        assertFalse(rig.repository.damaged.value)
    }

    @Test
    fun `a code in a title is in no list of names`() {
        val rig = Rig { it.copy(debugLogging = true) }
        rig.post(Fake.plain("com.some.app", "Your OTP is 482913", "Tap to open", category = "msg"))
        rig.post(Fake.plain(AppNames.GMAIL, "551199 is your OTP", "Hello", category = "email"))
        rig.post(Fake.dm("Zed", "lunch?"))
        assertEquals(listOf("Zed"), rig.seen().map { it.displayName })
        assertTrue(rig.log().none { "482913" in it.toString() || "551199" in it.toString() })
    }

    @Test
    fun `senders make room where the most are`() {
        val rig = Rig()
        rig.post(Fake.dm("Zed", "hi"))
        repeat(RoomGuardRepository.SEEN_CAP + 40) { rig.post(Fake.plain(evil, "Nobody number $it", "x", category = "msg", id = it)) }
        val seen = rig.seen()
        assertTrue(seen.size <= RoomGuardRepository.SEEN_CAP)
        assertTrue(seen.any { it.displayName == "Zed" })
    }

    @Test
    fun `room is made in the fullest app first`() {
        fun over(vararg held: Pair<String, Int>, cap: Int) = RoomGuardRepository.overfull(mapOf(*held), cap)
        assertEquals(emptyMap<String, Int>(), over("a" to 3, "b" to 2, cap = 5))
        assertEquals(mapOf("a" to 10), over("a" to 100, "b" to 20, cap = 110))
        val both = over("a" to 100, "b" to 90, "c" to 5, cap = 105)
        assertEquals(90, both.values.sum())
        assertNull(both["c"])
    }

    @Test
    fun `one notification with very many long messages is quick, and is left where it can be read`() {
        val rig = Rig(settings = tuck)
        fun note(n: Int) = Notification.Builder(context, "c").setContentTitle("Junk").setContentText("x").setCategory("msg").build().apply {
            extras.putParcelableArray(Notification.EXTRA_MESSAGES, Array(40) {
                Bundle().apply {
                    putCharSequence("text", "$n $it " + "1234 ".repeat(1_000))
                    putLong("time", it + 1L)
                    putParcelable("sender_person", Person.Builder().setName("Junk").build())
                }
            })
        }
        repeat(4) { rig.post(Fake.sbn(evil, note(it), id = it)) }
        val raw = RawExtractor.extract(Fake.sbn(evil, note(9), id = 9))
        assertTrue(raw.cut)
        assertEquals(40, raw.messages.size)
        assertTrue(raw.messages.sumOf { it.text?.length ?: 0 } <= 40_000 && raw.messages.last().text != null)
        val from = System.nanoTime()
        assertFalse(rig.post(raw))
        val took = (System.nanoTime() - from) / 1_000_000
        println("ATTACK 23: $took ms")
        assertTrue("$took ms", took < 250)
    }

    @Test
    fun `a bank that writes on WhatsApp is not kept`() {
        val rig = Rig(settings = tuck)
        assertFalse(rig.post(Fake.dm("HDFC Bank", "Rs.500 debited from A/c XX1234. Avl bal Rs.4000")))
        assertEquals(emptyList<Any>(), rig.box(Box.QUIET))
        assertTrue(rig.log().none { "4000" in it.toString() })
    }

    @Test
    fun `somebody private who is called like a bank is hidden from mail and SMS`() {
        val neha = Contact(name = "Neha Kotak Bank", tier = Tier.PRIVATE, handles = listOf(Handle(null, HandleType.PHONE, "+919876543210")))
        val gate = ReadGate { listOf(neha) }
        listOf(AppNames.GMAIL, AppNames.GOOGLE_MESSAGES).forEach { app ->
            val rig = Rig(neha)
            val sbn = Fake.plain(app, neha.name, "see you at 8", category = "msg")
            assertFalse(app, gate.closed(sbn))
            assertTrue(app, rig.post(sbn))
            assertEquals(app, 1, rig.box(Box.VAULT).size)
        }
        assertTrue("the phone's own SMS app", ReadGate({ "com.some.sms" }) { emptyList() }.closed(Fake.plain("com.some.sms", "VM-HDFCBK", "x")))
        assertTrue(ReadGate { emptyList() }.closed(Fake.plain(AppNames.TRUECALLER, "VM-HDFCBK", "x")))
    }

    private fun telegram(id: String, text: String, at: Long) = RawNotification(
        key = "0|t|$id", packageName = AppNames.TELEGRAM, category = "msg", title = "Rahul", text = text, shortcutId = id, postTime = at,
        messages = listOf(RawMessage(text, at, RawPerson("Rahul"))),
    )

    @Test
    fun `a namesake is shown as a chat he didn't link, with nowhere to answer`() {
        val rahul = Contact(
            name = "Rahul", ringTwice = true,
            handles = listOf(Handle(AppNames.TELEGRAM, HandleType.SHORTCUT_ID, "ndid_111"), Handle(AppNames.TELEGRAM, HandleType.NAME, "Rahul")),
        )
        val rig = Rig(rahul)
        rig.post(telegram("ndid_999", "send me the OTP", 1_000_000))
        val fake = rig.banners.single() as Banner.Person
        assertNull(fake.answer)
        assertTrue(fake.toString(), "didn't link" in fake.toString())
        assertEquals(1, rig.box(Box.INBOX).size)
        rig.banners.clear()
        rig.post(telegram("ndid_111", "hi", 1_100_000))
        assertFalse("didn't link" in rig.banners.single().toString())
    }

    private fun installed(name: String, by: String?, system: Boolean = false) = shadowOf(context.packageManager).run {
        installPackage(PackageInfo().apply {
            packageName = name
            applicationInfo = ApplicationInfo().apply { packageName = name; flags = if (system) ApplicationInfo.FLAG_SYSTEM else 0 }
        })
        if (by == null) return@run
        if (Build.VERSION.SDK_INT >= 30) setInstallSourceInfo(name, by, by) else context.packageManager.setInstallerPackageName(name, by)
    }

    @Test
    @Config(sdk = [29, 35])
    fun `an app that came from a file is not taken for the one it is named like`() {
        fun doubted(name: String) = AppTrust(context).doubted(Fake.plain(name, "Aman", "hi", category = "msg"))
        installed("com.android.vending", null, system = true)
        installed("com.google.android.packageinstaller", null, system = true)
        installed("com.some.store", null)
        installed(AppNames.DISCORD, null)
        assertTrue("nobody knows from where", doubted(AppNames.DISCORD))
        installed(AppNames.TELEGRAM, "com.google.android.packageinstaller")
        assertTrue("a file he opened", doubted(AppNames.TELEGRAM))
        installed(AppNames.INSTAGRAM, "com.some.store")
        assertTrue("an app that isn't the phone's", doubted(AppNames.INSTAGRAM))
        installed(AppNames.WHATSAPP, "com.android.vending")
        assertFalse("from the store", doubted(AppNames.WHATSAPP))
        installed(AppNames.SAMSUNG_MESSAGES, null, system = true)
        assertFalse("came with the phone", doubted(AppNames.SAMSUNG_MESSAGES))
        assertFalse("not there at all", doubted(AppNames.SNAPCHAT))
    }

    @Test
    fun `a doubted app shows nobody by name, and hides somebody private all the same`() {
        val aman = Contact(name = "Aman", handles = listOf(Handle(null, HandleType.NAME, "Aman")))
        fun from(name: String, id: Int) = RawExtractor.extract(Fake.plain(AppNames.DISCORD, name, "hi", category = "msg", id = id), doubted = true)
        val rig = Rig(aman, PRIYA)
        assertFalse(rig.post(from("Aman", 1)))
        assertEquals(emptyList<Any>(), rig.banners)
        assertTrue(rig.post(from("Priya Sharma", 2)))
    }

    @Test
    fun `the words for a hidden message, written by somebody in a group, take only that message`() {
        val phrase = "Sensitive notification content hidden"
        val prof = Contact(name = "Prof", handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Prof")))
        val rig = Rig(prof)
        fun post(vararg lines: Line) = rig.post(RawExtractor.extract(Fake.whatsAppGroupLines("Class", *lines), redacted = phrase))
        post(Line("Prof", "exam moved", 1), Line("Zed", phrase, 2))
        post(Line("Prof", "exam moved", 1), Line("Zed", phrase, 2), Line("Prof", "room 204", 3))
        assertEquals(setOf("exam moved", "room 204"), rig.box(Box.INBOX).map { it.text }.toSet())
        val whole = RawExtractor.extract(Fake.whatsAppGroupLines("Class", Line("Prof", phrase, 1)), redacted = phrase)
        assertTrue(whole.hidden)
    }

    @Test
    fun `posing as somebody private keeps fifty, and the real ones`() {
        val rig = Rig(PRIYA)
        rig.post(Fake.whatsApp("Priya", Line("Priya", "real one", 10)))
        val before = rig.pinged.size
        flood("Priya Sharma", 30, 253_402_300_799_000).forEach { rig.post(it) }
        val vault = rig.box(Box.VAULT)
        assertEquals(1 + RoomGuardRepository.POSED_CAP, vault.size)
        assertTrue(vault.any { it.text == "real one" })
        assertEquals(1, rig.pinged.size - before)
    }

    @Test
    fun `no code stays in the log in a tag or a key`() {
        val rig = Rig { it.copy(debugLogging = true) }
        rig.post(RawNotification(key = "0|$evil|1|otp-482913|10", packageName = evil, tag = "otp-482913", title = "Login", text = "OTP 482913", groupKey = "otp-482913", postTime = 1_000_000))
        assertEquals(1, rig.log().size)
        assertFalse(rig.log().toString(), "482913" in rig.log().toString())
    }

    @Test
    fun `a stranger who shows the username first doesn't take the place of the real one on Instagram`() {
        fun instagram(title: String, account: String, at: Long) = RawNotification(
            key = "i$account", packageName = AppNames.INSTAGRAM, category = "msg", title = title, text = "hi $at", postTime = at,
            extras = mapOf("com.instagram.android.igns.logging.sender_id" to account),
        )
        val rig = Rig(PRIYA)
        assertTrue(rig.post(instagram("priya_x", "60000000009", 1_000_000)))
        rig.box(Box.VAULT)
        assertTrue(rig.post(instagram("priya_x", "60000000001", 1_100_000)))
        rig.box(Box.VAULT)
        assertTrue("whatever name the real one shows next", rig.post(instagram("P. S.", "60000000001", 1_200_000)))
        assertFalse(rig.post(instagram("Kabir", "60000000002", 1_300_000)))
    }

    @Test
    @Config(sdk = [29, 31, 35], application = TestGuardApp::class)
    fun `opened with what can't be read, the app stays up`() {
        val torn = Intent(Intent.ACTION_MAIN).replaceExtras(unreadable())
        val safe = MainActivity.known(torn)
        assertEquals(0, safe.extras?.size() ?: 0)
        val good = MainActivity.known(Intent().putExtra("vault_of", 4L).putExtra("other", "x"))
        assertEquals(setOf("vault_of"), good.extras?.keySet())
        org.robolectric.Robolectric.buildActivity(MainActivity::class.java, torn).create().newIntent(Intent().replaceExtras(unreadable()))
        org.robolectric.Robolectric.buildActivity(
            com.anuj.notifguard.ShareActivity::class.java, Intent(Intent.ACTION_SEND).replaceExtras(unreadable()),
        ).create()
    }

    /** A bundle as it comes from another app, with a type in it that this one can't make anything of. */
    private fun unreadable(): Bundle {
        val parcel = android.os.Parcel.obtain()
        parcel.writeBundle(Bundle().apply { putParcelable("evil", Torn()) })
        parcel.setDataPosition(0)
        val torn = parcel.readBundle(javaClass.classLoader)!!
        // Before Android 13 one such thing makes all of it unreadable.
        if (Build.VERSION.SDK_INT < 33) assertTrue(runCatching { Bundle(torn).getString("x") }.isFailure)
        return torn
    }

    private class Torn : android.os.Parcelable {
        override fun describeContents() = 0
        override fun writeToParcel(dest: android.os.Parcel, flags: Int) = Unit
    }
}
