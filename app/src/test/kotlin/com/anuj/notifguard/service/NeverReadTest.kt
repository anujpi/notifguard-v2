package com.anuj.notifguard.service

import android.app.Notification
import android.os.Bundle
import android.os.Looper
import android.service.notification.StatusBarNotification
import com.anuj.notifguard.Fake
import com.anuj.notifguard.FakeCrypto
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.Opened
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.RoomGuardRepository
import com.anuj.notifguard.data.SeenSender
import com.anuj.notifguard.data.StoredMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val SMS = AppNames.GOOGLE_MESSAGES
private const val BANK = "com.snapwork.hdfc"

/** Every word put into [of], each writing down its key the moment it is looked at. */
private class Watched(of: StatusBarNotification, words: String) {
    val read = LinkedHashSet<String>()

    private inner class Words(private val key: String, private val value: String) : CharSequence {
        override val length get() = value.length.also { read += key }
        override fun get(index: Int) = value[index].also { read += key }
        override fun subSequence(startIndex: Int, endIndex: Int) = value.subSequence(startIndex, endIndex).also { read += key }
        override fun toString() = value.also { read += key }
    }

    init {
        val extras = of.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        extras.putCharSequence(Notification.EXTRA_TITLE, Words(Notification.EXTRA_TITLE, title))
        listOf(
            Notification.EXTRA_TITLE_BIG, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT,
            Notification.EXTRA_SUMMARY_TEXT, Notification.EXTRA_CONVERSATION_TITLE, "android.anythingElse",
        ).forEach { extras.putCharSequence(it, Words(it, words)) }
        extras.putCharSequenceArray(Notification.EXTRA_TEXT_LINES, arrayOf(Words(Notification.EXTRA_TEXT_LINES, words)))
        val message = Bundle().apply { putCharSequence("text", Words(Notification.EXTRA_MESSAGES, words)) }
        extras.putParcelableArray(Notification.EXTRA_MESSAGES, arrayOf(message))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestGuardApp::class)
class NeverReadListenerTest {
    private val words = "Rs.500 debited from A/c XX1234. OTP 482913"

    @Test
    fun `the watch sees a notification being read`() {
        val sbn = Fake.plain(SMS, "VM-HDFCBK", words)
        val watched = Watched(sbn, words)
        RawExtractor.extract(sbn)
        assertTrue(Notification.EXTRA_TEXT in watched.read)
    }

    @Test
    fun `nothing of it is read or kept, live, swept, as a sibling or in the shade`() {
        val graph = (RuntimeEnvironment.getApplication() as GuardApp).graph
        runBlocking {
            graph.repository.awaitReady()
            graph.repository.saveContact(PRIYA)
            graph.repository.updateSettings {
                GuardSettings(debugLogging = true, codesThrough = true, appModes = mapOf(SMS to OthersMode.TUCK_AWAY))
            }
        }
        val service = Robolectric.buildService(GuardListenerService::class.java).create().get()
        val shadow = shadowOf(service)
        fun grouped(pkg: String, title: String, text: String, id: Int, summary: Boolean = false) = Fake.sbn(
            pkg,
            Notification.Builder(service, "c").setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title).setContentText(text).setGroup("g").setGroupSummary(summary).build(),
            id = id,
        )
        val text = grouped(SMS, "VM-HDFCBK", words, 1)
        val app = grouped(BANK, "HDFC", words, 2)
        val mail = grouped(AppNames.GMAIL, "HDFC Bank InstaAlerts", words, 4)
        val watchedMail = Watched(mail, words)
        val watchedText = Watched(text, words)
        val watchedApp = Watched(app, words)
        // Its bundle's summary would be tucked away, and take the text with it.
        val summary = grouped(SMS, "Messages", "2 new messages", 3, summary = true)
        listOf(text, app, mail, summary).forEach(shadow::addActiveNotification)

        fun idle() = repeat(40) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        service.onListenerConnected()
        idle()
        listOf(text, app, mail, summary).forEach(service::onNotificationPosted)
        idle()
        // A removal has the whole shade read again, for the sake of the private person.
        service.onNotificationRemoved(Fake.plain("com.other", "a", "b"))
        idle()
        val extract = GuardListenerService::class.java.getDeclaredMethod("extract", StatusBarNotification::class.java)
            .apply { isAccessible = true }
        val bare = listOf(text, app, mail).map { extract.invoke(service, it) as RawNotification }

        assertEquals(setOf(Notification.EXTRA_TITLE), watchedText.read)
        assertEquals(setOf(Notification.EXTRA_TITLE), watchedMail.read)
        assertEquals(emptySet<String>(), watchedApp.read)
        bare.forEach {
            assertTrue(it.unread)
            assertNull(it.title)
            assertNull(it.text)
        }
        assertEquals(setOf(text.key, app.key, mail.key, summary.key), service.activeNotifications.map { it.key }.toSet())
        runBlocking {
            graph.processor.flush()
            Box.entries.forEach { box -> assertTrue(graph.repository.messages(box).first().none { it.packageName == BANK }) }
            assertTrue(graph.repository.messages(Box.QUIET).first().none { "debited" in it.text })
            assertTrue(graph.repository.seenSenders().first().none { it.packageName == BANK || "VM-" in it.displayName })
            assertTrue(graph.repository.habits.all().first().isEmpty())
            assertTrue(graph.repository.dues.all().first().isEmpty())
            val log = graph.repository.debugLog().first()
            assertTrue(log.none { it.raw.key in setOf(text.key, app.key, mail.key) })
            assertFalse(log.toString(), "482913" in log.toString())
        }
        listOf(text, app).forEach { assertFalse(graph.chats.open(it.key, it.packageName) == Opened.ACTION) }
        service.onDestroy()
    }
}

@RunWith(RobolectricTestRunner::class)
class NeverReadPipelineTest {
    private fun pings(settings: (GuardSettings) -> GuardSettings, pkg: String, replay: Boolean = false, importance: Int = 3, flags: Int = 0): Int {
        // What the rig before saved is still there.
        val rig = Rig(settings = { settings(GuardSettings()) })
        repeat(2) { rig.processor.passed("k", pkg, 1_000, importance, replay, flags) }
        return rig.pinged.size
    }

    @Test
    fun `it pings only for what he asked to hear, and once`() {
        assertEquals(0, pings({ it }, SMS))
        assertEquals(0, pings({ it }, BANK))
        assertEquals(1, pings({ it.copy(codesThrough = true) }, SMS))
        assertEquals(0, pings({ it.copy(codesThrough = true, moneyOut = true) }, AppNames.GMAIL))
        assertEquals(0, pings({ it.copy(codesThrough = true) }, BANK))
        assertEquals(1, pings({ it.copy(moneyOut = true) }, SMS))
        assertEquals(1, pings({ it.copy(moneyOut = true) }, BANK))
        assertEquals(1, pings({ it.copy(allowedPackages = setOf(BANK)) }, BANK))
        assertEquals(1, pings({ it.copy(allowedPackages = setOf(SMS)) }, SMS))
        val on: (GuardSettings) -> GuardSettings = { it.copy(moneyOut = true) }
        assertEquals(0, pings({ it.copy(moneyOut = true, guardOn = false) }, BANK))
        assertEquals(0, pings(on, BANK, replay = true))
        assertEquals(0, pings(on, BANK, importance = 2))
        assertEquals(0, pings(on, BANK, flags = Notification.FLAG_ONGOING_EVENT))
        assertEquals(0, pings(on, BANK, flags = Notification.FLAG_GROUP_SUMMARY))
    }

    @Test
    fun `the log holds no word of a code or bank text, whoever hands it in`() {
        val rig = Rig(settings = { it.copy(debugLogging = true) })
        val raw = RawNotification("k", SMS, title = "Zed", text = "your OTP is 482913", people = emptyList())
        runBlocking { rig.repository.logRaw(raw, "tap") }
        rig.post(Fake.dm("Neha", "marmalade OTP 551199"))
        val entries = rig.log()
        assertEquals(2, entries.size)
        entries.forEach { entry ->
            val all = entry.toString()
            listOf("482913", "551199", "marmalade", "Neha").forEach { assertFalse("$it in $all", it in all) }
        }
    }

    @Test
    fun `what older versions kept is cleared once, and nothing of picked or private people`() {
        val crypto = FakeCrypto()
        val rahul = Contact(name = "Rahul", handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Rahul")))
        val priya = Contact(name = "Priya", tier = Tier.PRIVATE, handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Priya")))
        val rig = Rig(rahul, priya, crypto = crypto)
        val prefs = rig.context.getSharedPreferences("guard_settings", 0)
        fun cleaned() {
            repeat(500) {
                if (prefs.getBoolean("never_read_cleaned", false)) return
                Thread.sleep(10)
            }
            error("Never cleaned")
        }
        cleaned()
        val id = rig.repository.contacts.value.single { it.name == "Rahul" }.id
        val private = rig.repository.contacts.value.single { it.name == "Priya" }.id
        val soon = System.currentTimeMillis() + 3_600_000
        fun row(box: Box, sender: String, text: String, contact: Long? = null, pkg: String = SMS) =
            StoredMessage(0, box, contact, pkg, null, sender, text, 1_000, false, "k")
        val export = java.io.File(rig.context.cacheDir, "debug/x.json")
        runBlocking {
            rig.repository.addMessages(
                listOf(
                    row(Box.QUIET, "VM-HDFCBK", "your parcel is here"),
                    row(Box.QUIET, "HDFC", "anything", pkg = BANK),
                    row(Box.QUIET, "Axis Bank", "Your statement is ready", pkg = AppNames.GMAIL),
                    row(Box.QUIET, "Zed", "your OTP is 482913", pkg = AppNames.WHATSAPP),
                    row(Box.INBOX, "Shop", "Rs 40 spent on card ending 12"),
                    row(Box.QUIET, "Zed", "lunch?", pkg = AppNames.WHATSAPP),
                    row(Box.INBOX, "Rahul", "OTP is 111222", id, AppNames.WHATSAPP),
                    row(Box.VAULT, "VM-HDFCBK", "OTP is 333444", private),
                ),
            )
            rig.repository.dues.all().first()
            rig.repository.recordSeen(SeenSender(0, SMS, "VM-HDFCBK", false, emptyList(), soon))
            rig.repository.recordSeen(SeenSender(0, SMS, "MOM", false, emptyList(), soon))
            rig.repository.habits.signal(SeenSender(0, SMS, "VM-HDFCBK", false, emptyList(), soon), true, 1)
            rig.repository.logRaw(RawNotification("k", SMS), "x")
        }
        export.parentFile!!.mkdirs()
        export.writeText("x")
        prefs.edit().remove("never_read_cleaned").commit()
        val again = RoomGuardRepository(rig.context, crypto, CoroutineScope(SupervisorJob() + Dispatchers.IO))
        cleaned()
        runBlocking {
            again.awaitReady()
            assertEquals(listOf("lunch?"), again.messages(Box.QUIET).first().map { it.text })
            assertEquals(listOf("OTP is 111222"), again.messages(Box.INBOX).first().map { it.text })
            assertEquals(listOf("OTP is 333444"), again.messages(Box.VAULT).first().map { it.text })
            assertEquals(listOf("MOM"), again.seenSenders().first().map { it.displayName })
            assertTrue(again.habits.all().first().isEmpty())
            assertTrue(again.debugLog().first().isEmpty())
        }
        assertFalse(export.exists())
        again.close()
    }
}

@RunWith(RobolectricTestRunner::class)
class BankBlockTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val asked = mutableListOf<List<String>>()
    private val label = { app: String -> app.substringAfterLast('.') }

    @Test
    fun `asked once, without what he lets through or linked somebody in`() {
        val banks = BankBlock(context, sdk = 34)
        assertEquals("Never read", banks.says(label))
        val linked = listOf(Contact(name = "x", handles = listOf(Handle("com.phonepe.app", HandleType.NAME, "x"))))
        val settings = GuardSettings(allowedPackages = setOf("net.one97.paytm"))
        banks.connected(linked, settings, 100, asked::add)
        banks.connected(linked, settings, 200, asked::add)
        val apps = asked.single()
        assertTrue(BANK in apps)
        assertFalse("com.phonepe.app" in apps || "net.one97.paytm" in apps)
        assertEquals("Android was asked to block them", banks.says(label))
    }

    @Test
    fun `one that still arrives is named, and asked for once if it was left out`() {
        val banks = BankBlock(context, sdk = 34)
        banks.connected(emptyList(), GuardSettings(allowedPackages = setOf(BANK)), 100, asked::add)
        // Was in the shade before the asking.
        banks.arrived(BANK, 50, emptyList(), GuardSettings(), asked::add)
        assertEquals("Android was asked to block them", banks.says(label))
        banks.arrived(BANK, 150, emptyList(), GuardSettings(), asked::add)
        banks.arrived(BANK, 160, emptyList(), GuardSettings(), asked::add)
        assertEquals(2, asked.size)
        assertTrue(BANK in asked.last())
        assertEquals("hdfc can still reach Raku", banks.says(label))
        // He went to block it, so what came before says nothing any more.
        banks.looked(200)
        assertEquals("Android was asked to block them", banks.says(label))
        banks.arrived(BANK, 210, emptyList(), GuardSettings(), asked::add)
        assertEquals("hdfc can still reach Raku", banks.says(label))
    }

    @Test
    fun `not with money out on, nor before Android 12`() {
        BankBlock(context, sdk = 34).connected(emptyList(), GuardSettings(moneyOut = true), 1, asked::add)
        BankBlock(context, sdk = 30).connected(emptyList(), GuardSettings(), 1, asked::add)
        assertTrue(asked.isEmpty())
        assertEquals("Never read", BankBlock(context, sdk = 30).says(label))
    }
}
