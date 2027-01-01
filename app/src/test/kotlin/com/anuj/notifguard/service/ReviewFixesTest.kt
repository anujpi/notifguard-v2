package com.anuj.notifguard.service

import android.app.Notification
import android.app.NotificationManager
import android.provider.Settings
import com.anuj.notifguard.Fake
import com.anuj.notifguard.WatchedCrypto
import kotlinx.coroutines.runBlocking
import com.anuj.notifguard.R
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.Tier
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
class ReviewFixesTest {
    private val roomie = Contact(name = "Roomie", tier = Tier.PRIVATE, handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Roomie")))

    private fun until(what: String, done: () -> Boolean) {
        repeat(200) {
            shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            if (done()) return
            Thread.sleep(10)
        }
        throw AssertionError(what)
    }

    @Test
    fun `the count comes back after a restart, and stays off the lock screen`() {
        val rig = Rig(roomie)
        val manager = rig.context.getSystemService(NotificationManager::class.java)
        fun notes() = manager.activeNotifications.filter { it.tag == "private" }
        fun run(restarts: Int): CoroutineScope {
            Settings.Global.putInt(rig.context.contentResolver, Settings.Global.BOOT_COUNT, restarts)
            return CoroutineScope(Dispatchers.Main).also { it.launch { PrivateNotes(rig.context, rig.repository).follow() } }
        }
        rig.post(Fake.whatsApp("Roomie", Fake.Line("Roomie", "hey", 1_000)))
        var scope = run(1)
        until("no count") { notes().size == 1 }
        assertEquals(Notification.VISIBILITY_SECRET, notes().single().notification.visibility)
        scope.cancel()

        // He swiped it away: the same count stays away.
        manager.cancelAll()
        scope = run(1)
        repeat(20) { shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(10)); Thread.sleep(5) }
        assertEquals(0, notes().size)
        scope.cancel()

        // A restart took it, not he.
        scope = run(2)
        until("not back after a restart") { notes().size == 1 }
        scope.cancel()
    }

    @Test
    fun `a count that is up stays while what is saved can't be read`() {
        val crypto = WatchedCrypto()
        val first = Rig(roomie, crypto = crypto)
        val manager = first.context.getSystemService(NotificationManager::class.java)
        fun notes() = manager.activeNotifications.filter { it.tag == "private" }
        fun follow(rig: Rig) = CoroutineScope(Dispatchers.Main).also { it.launch { PrivateNotes(rig.context, rig.repository).follow() } }
        first.post(Fake.whatsApp("Roomie", Fake.Line("Roomie", "hey", 1_000)))
        var scope = follow(first)
        until("no count") { notes().size == 1 }
        scope.cancel()
        runBlocking { first.processor.flush() }
        first.repository.close()

        crypto.withheld = true
        scope = follow(Rig(crypto = crypto))
        repeat(20) { shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(10)); Thread.sleep(5) }
        assertEquals(1, notes().size)
        scope.cancel()
    }

    @Test
    fun `a chat that joins a bundle while it is looked at does not go with it`() {
        val rig = Rig(roomie)
        fun raw(key: String, summary: Boolean, title: String, vararg lines: String) = RawNotification(
            key = key, packageName = AppNames.WHATSAPP, postTime = 1_000, category = "msg", title = title, text = "hi",
            groupKey = "bundle", isGroupSummary = summary, textLines = lines.toList(),
        )
        rig.shade.shown["s"] = raw("s", true, "WhatsApp", "Roomie: hi")
        // Runs what is asked of it only after somebody else's chat has come.
        val late = object : kotlinx.coroutines.CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
                block.run()
                rig.shade.shown["c"] = raw("c", false, "Kabir")
            }
        }
        rig.newProcessor(reading = late).removed(rig.shade)
        until("never looked") { "c" in rig.shade.shown }
        repeat(10) { shadowOf(android.os.Looper.getMainLooper()).idle() }
        assertEquals(setOf("s", "c"), rig.shade.shown.keys)

        // And with nobody else in it, it goes.
        rig.shade.shown.remove("c")
        rig.newProcessor().removed(rig.shade)
        until("the summary stayed") { rig.shade.shown.isEmpty() }
    }

    @Test
    fun `nothing stored goes to a cloud or a new phone`() {
        val xml = Rig(roomie).context.resources.getXml(R.xml.data_extraction_rules)
        val left = HashMap<String, MutableSet<String>>()
        var section = ""
        while (xml.next() != XmlPullParser.END_DOCUMENT) if (xml.eventType == XmlPullParser.START_TAG) when (xml.name) {
            "cloud-backup", "device-transfer" -> section = xml.name
            "exclude" -> left.getOrPut(section) { mutableSetOf() } += xml.getAttributeValue(null, "domain")
        }
        for (s in listOf("cloud-backup", "device-transfer")) assertTrue(s, left[s].orEmpty().containsAll(listOf("root", "file", "database", "sharedpref", "external")))
    }
}
