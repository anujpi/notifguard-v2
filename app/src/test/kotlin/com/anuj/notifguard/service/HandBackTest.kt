package com.anuj.notifguard.service

import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.Fake
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.overlay.Banner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Private banners the screen went off on are shown again at unlock. */
@RunWith(RobolectricTestRunner::class)
class HandBackTest {
    private val zoya = Contact(name = "Zoya", tier = Tier.PRIVATE)

    private fun Rig.privates() = banners.filterIsInstance<Banner.Private>()

    /** The screen goes off with everything shown so far still unseen. */
    private fun Rig.screenOff() {
        val unseen = privates()
        banners.clear()
        locked = true
        unseen.forEach(handBack)
    }

    private fun Rig.unlock() {
        locked = false
        processor.unlocked()
    }

    @Test
    fun `it plays again at unlock, once, and the lock screen says it came`() {
        val rig = Rig(PRIYA)
        rig.post(Fake.dm("Priya", "one"))
        rig.screenOff()
        assertEquals(1, rig.onLock)
        rig.unlock()
        assertEquals(listOf("one" to 1), rig.privates().map { it.text to it.count })
        assertNull(rig.onLock)
        rig.processor.unlocked()
        assertEquals(1, rig.banners.size)
    }

    @Test
    fun `what came since is counted with it, by person`() {
        val rig = Rig(PRIYA, zoya)
        rig.post(Fake.dm("Priya", "one"))
        rig.post(Fake.dm("Zoya", "hi", time = 5001))
        rig.screenOff()
        rig.post(Fake.dm("Priya", "two", time = 6000))
        assertEquals(3, rig.onLock)
        rig.unlock()
        assertEquals(listOf(Triple(PRIYA.name, "two", 2), Triple("Zoya", "hi", 1)), rig.privates().map { Triple(it.contact.name, it.text, it.count) })
    }

    @Test
    fun `one replayed and missed again comes once more, and its tap still opens the chat`() {
        val rig = Rig(PRIYA)
        rig.post(Fake.dm("Priya", "one"))
        rig.screenOff()
        rig.unlock()
        rig.screenOff()
        rig.unlock()
        val banner = rig.privates().single()
        assertEquals(1, banner.count)
        banner.onOpen()
        assertEquals(1, rig.opened.size)
    }

    @Test
    fun `without a lock note when he turned it off`() {
        val rig = Rig(PRIYA) { it.copy(privateOnLock = false) }
        rig.post(Fake.dm("Priya", "one"))
        rig.screenOff()
        assertNull(rig.onLock)
        rig.unlock()
        assertEquals(1, rig.banners.size)
    }
}
