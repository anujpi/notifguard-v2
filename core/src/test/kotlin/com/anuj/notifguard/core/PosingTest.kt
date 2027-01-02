package com.anuj.notifguard.core

import com.anuj.notifguard.core.Samples.WA
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Any app can title a notification with a person's name. */
class PosingTest {
    private val other = "com.some.game"
    private val matcher = DefaultIdentityMatcher()
    private val parser = DefaultNotificationParser()

    private val picked = Contact(id = 1, name = "Rahul", handles = listOf(Samples.name("Rahul")))
    private val private = Contact(id = 2, name = "Priya", tier = Tier.PRIVATE)

    private fun posted(title: String, app: String = other) = Samples.app(app, title, "send me money", "msg")

    private fun match(raw: RawNotification, vararg contacts: Contact) = matcher.match(parser.parse(raw), contacts.toList())

    private fun decide(raw: RawNotification, vararg contacts: Contact) = DefaultGuardEngine().decide(raw, contacts.toList(), GuardSettings())

    @Test
    fun `a picked name from an app that isn't about people is nobody`() {
        assertNull(match(posted("Rahul"), picked))
        assertNull(match(posted("Rahul"), picked.copy(handles = emptyList())))
        val decision = decide(posted("Rahul"), picked)
        assertNull(decision.contact)
        assertFalse(decision.showBanner)
        assertEquals(AlertKind.NONE, decision.alert)
    }

    @Test
    fun `it counts from apps about people, and from any app somebody's chat is linked from`() {
        listOf(WA, AppNames.GMAIL, AppNames.SAMSUNG_MESSAGES, AppNames.TELECOM).forEach {
            assertEquals(it, picked, match(posted("Rahul", it), picked)?.contact)
        }
        val elsewhere = Contact(id = 3, name = "Aman", handles = listOf(Samples.name("Aman", other)))
        assertEquals(picked, match(posted("Rahul"), picked, elsewhere)?.contact)
        // Switched off, their links still say what the app is.
        assertEquals(picked, match(posted("Rahul"), picked, elsewhere.copy(enabled = false))?.contact)
    }

    @Test
    fun `a private name from such an app is hidden all the same, and marked`() {
        val decision = decide(posted("Priya"), private)
        assertEquals(Shade.CANCEL, decision.shade)
        assertEquals(StoreIn.VAULT, decision.storeIn)
        assertEquals(AlertKind.PRIVATE, decision.alert)
        assertTrue(decision.posed)
        assertFalse(decide(posted("Priya", WA), private).posed)
        assertFalse(decide(posted("Priya"), private.copy(handles = listOf(Samples.name("Priya", other)))).posed)
    }
}
