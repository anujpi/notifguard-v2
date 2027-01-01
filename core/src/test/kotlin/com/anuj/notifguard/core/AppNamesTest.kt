package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNamesTest {
    @Test
    fun `known and unknown apps get labels`() {
        assertEquals("WhatsApp", AppNames.label("com.whatsapp"))
        assertEquals("Phone", AppNames.label("com.samsung.android.incallui"))
        assertEquals("Swiggy", AppNames.label("in.example.swiggy"))
    }

    @Test
    fun `signal is a chat app under its own name`() {
        assertEquals("Signal", AppNames.label("org.thoughtcrime.securesms"))
        assertTrue(AppNames.SIGNAL in AppNames.chat)
        val raw = RawNotification("s", AppNames.SIGNAL, title = "Rahul", text = "hi")
        assertEquals(ConversationKind.DIRECT, DefaultNotificationParser().parse(raw).kind)
        val waiting = raw.copy(title = "Signal", text = "You may have new messages")
        assertEquals(ConversationKind.OTHER, DefaultNotificationParser().parse(waiting).kind)
    }

    @Test
    fun `phone packages are one app`() {
        assertTrue(AppNames.samePackage(AppNames.SAMSUNG_DIALER, AppNames.TELECOM))
        assertFalse(AppNames.samePackage(AppNames.WHATSAPP, AppNames.WHATSAPP_BUSINESS))
    }
}
