package com.anuj.notifguard.service

import com.anuj.notifguard.overlay.Banner
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RehearseTest {
    @Test fun `the sample pings and shows a banner, and is filed nowhere`() {
        val rig = Rig()
        rig.processor.rehearse(sample("com.anuj.notifguard", banner = true))
        assertEquals(listOf("Sample"), rig.pinged)
        assertEquals("This is only a test", (rig.banners.single() as Banner.Person).text)
        com.anuj.notifguard.data.Box.entries.forEach { assertEquals(emptyList<Any>(), rig.box(it)) }
        assertEquals(emptyList<Any>(), rig.seen())
        assertEquals(emptyList<Any>(), rig.log())
    }

    @Test fun `with banners off it only pings`() {
        val rig = Rig()
        rig.processor.rehearse(sample("com.anuj.notifguard", banner = false))
        assertEquals(listOf("Sample"), rig.pinged)
        assertEquals(emptyList<Banner>(), rig.banners)
    }
}
