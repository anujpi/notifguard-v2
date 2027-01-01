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
    fun `phone packages are one app`() {
        assertTrue(AppNames.samePackage(AppNames.SAMSUNG_DIALER, AppNames.TELECOM))
        assertFalse(AppNames.samePackage(AppNames.WHATSAPP, AppNames.WHATSAPP_BUSINESS))
    }
}
