package com.anuj.notifguard.core

import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.Assert.assertEquals

class BannerStyleTest {
    /** People saved before there was a choice. */
    @Test
    fun `a contact stored without an animation gets the marble`() {
        val old = Json.encodeToString(Contact.serializer(), Contact(1, "Rahul"))
        assertEquals(false, "bannerStyle" in old)
        assertEquals(BannerStyle.MARBLE, Json.decodeFromString(Contact.serializer(), old).bannerStyle)
    }
}
