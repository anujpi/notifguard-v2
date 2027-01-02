package com.anuj.notifguard.service

import com.anuj.notifguard.Fake
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.core.PrivateReveal
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.overlay.BannerQueue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PosingPipelineTest {
    private val other = "com.some.game"

    private fun posed(text: String) = Fake.plain(other, "Priya Sharma", text, category = "msg")

    @Test
    fun `a private name from another app is hidden, with no words and no way into its notification`() {
        val rig = Rig(PRIYA) { it.copy(privateReveal = PrivateReveal.SHOW_MESSAGE) }
        assertEquals(true, rig.post(posed("send money")))
        assertEquals(listOf("Priya Sharma"), rig.pinged)
        val banner = rig.banners.single() as Banner.Private
        assertEquals("", banner.text)
        assertEquals(PrivateReveal.ANIMATION_ONLY, banner.reveal)
        banner.onOpen()
        assertEquals(listOf(""), rig.opened)
        assertEquals(listOf<String?>(null), rig.links)
        val kept = rig.box(Box.VAULT).single()
        assertEquals("send money", kept.text)
        assertEquals("", kept.notificationKey)
    }

    @Test
    fun `it takes neither the words nor the tap of what already waits`() {
        val rig = Rig(PRIYA)
        rig.locked = true
        rig.post(Fake.whatsApp("Priya", Fake.Line("Priya", "real one", 10)))
        rig.post(posed("fake one"))
        rig.locked = false
        rig.processor.unlocked()
        val banner = rig.banners.single() as Banner.Private
        assertEquals("real one" to 2, banner.text to banner.count)

        val queue = BannerQueue()
        queue.offer(banner)
        queue.offer(banner.copy(text = "", count = 1, onOpen = {}))
        val shown = queue.current!!.banner as Banner.Private
        assertEquals("real one" to 3, shown.text to shown.count)
        assertEquals(banner.onOpen, shown.onOpen)
    }
}
