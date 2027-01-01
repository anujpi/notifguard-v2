package com.anuj.notifguard.service

import android.app.Application
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.Fake
import com.anuj.notifguard.Opened
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.overlay.Banner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** From a tap on a banner to the other app. */
@RunWith(RobolectricTestRunner::class)
class TapTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val store = ActionStore(context)
    private val link = "https://wa.me/919876543210"

    private fun action() = PendingIntent.getActivity(context, 0, Intent("chat"), PendingIntent.FLAG_IMMUTABLE)

    private fun started() = shadowOf(context).nextStartedActivity

    @Before
    fun installApps() {
        val packages = shadowOf(context.packageManager)
        val main = ComponentName(AppNames.WHATSAPP, "Main")
        packages.addActivityIfNotPresent(main)
        packages.addIntentFilterForActivity(
            main,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
    }

    @Test
    fun `a tap sends the notification's own action at once`() {
        store.remember("k", action())
        assertEquals(Opened.ACTION, store.open("k", AppNames.WHATSAPP, link))
        assertEquals("chat", started().action)
        assertNull(started())
    }

    @Test
    fun `a dead action gives way to the chat's link, inside the same app`() {
        val dead = action()
        store.remember("k", dead)
        dead.cancel()
        assertEquals(Opened.LINK, store.open("k", AppNames.WHATSAPP, link))
        val sent = started()
        assertEquals(link, sent.dataString)
        assertEquals(AppNames.WHATSAPP, sent.`package`)
    }

    @Test
    fun `with neither, as after a restart, the app is opened`() {
        assertEquals(Opened.APP, store.open("gone", AppNames.WHATSAPP))
        assertEquals(AppNames.WHATSAPP, started().component?.packageName)
    }

    @Test
    fun `a call with no app icon of its own opens the dialer, and an app that is gone says so`() {
        assertEquals(Opened.APP, store.open("gone", AppNames.TELECOM))
        assertEquals(Intent.ACTION_DIAL, started().action)
        assertEquals(Opened.NOTHING, store.open("gone", "no.such.app"))
        assertNull(started())
    }

    @Test
    fun `a link is made only for one person, and only from a full number`() {
        val roomie = Contact(name = "Roomie")
        fun linked(vararg handles: Handle) = roomie.copy(handles = handles.toList())
        val number = Handle(null, HandleType.PHONE, "+91 98765 43210")
        assertEquals(link, chatLink(AppNames.WHATSAPP, "919876543210@s.whatsapp.net", roomie))
        assertEquals(link, chatLink(AppNames.WHATSAPP_BUSINESS, "123456789012345@lid", linked(number)))
        assertNull("an id that is not a number", chatLink(AppNames.WHATSAPP, "123456789012345@lid", roomie))
        assertNull("no country", chatLink(AppNames.WHATSAPP, null, linked(number.copy(value = "98765 43210"))))
        assertNull("two numbers", chatLink(AppNames.WHATSAPP, null, linked(number, number.copy(value = "+91 91234 56789"))))
        assertNull("a group", chatLink(AppNames.WHATSAPP, "919876543210@s.whatsapp.net", null))
        assertNull(chatLink(AppNames.INSTAGRAM, null, linked(number)))
    }

    @Test
    fun `the log says what the tap did and how long it took, naming nobody`() {
        val rig = Rig(PRIYA, RAHUL, settings = { it.copy(debugLogging = true) })
        rig.post(Fake.dm("Priya", "are you up"))
        rig.opens = Opened.LINK
        (rig.banners.single() as Banner.Private).onOpen()

        val line = rig.log().map { it.reason }.single { ". Tap: " in it }
        assertTrue(line, Regex(".*Tap: ${Opened.LINK.said}, \\d+ ms").matches(line))
        val entry = rig.log().single { ". Tap: " in it.reason }
        assertFalse(entry.toString().contains("Priya"))
        assertFalse(entry.toString().contains("are you up"))
        assertEquals("the number she is linked by", link, rig.links.single())
        assertTrue(rig.box(Box.VAULT).all { it.read })
    }

    @Test
    fun `a tap that does not reach the chat leaves her message unread`() {
        val rig = Rig(PRIYA)
        rig.post(Fake.dm("Priya", "are you up"))
        val banner = rig.banners.single() as Banner.Private
        listOf(Opened.APP, Opened.NOTHING).forEach {
            rig.opens = it
            banner.onOpen()
            assertTrue(rig.box(Box.VAULT).none { message -> message.read })
        }
        rig.opens = Opened.ACTION
        banner.onOpen()
        assertTrue(rig.box(Box.VAULT).all { it.read })
    }
}
