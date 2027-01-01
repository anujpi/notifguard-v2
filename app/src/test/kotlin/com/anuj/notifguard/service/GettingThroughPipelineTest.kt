package com.anuj.notifguard.service

import com.anuj.notifguard.COLLEGE
import com.anuj.notifguard.Fake
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.overlay.Banner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GettingThroughPipelineTest {

    private val group = "CSE B 2027"

    @Test
    fun `a private person's unread message no longer swallows the group`() {
        val rig = Rig(PRIYA.copy(includeGroups = true), COLLEGE)
        val hers = Fake.Line("Priya", "see you tonight", 100)
        rig.post(Fake.whatsAppGroupLines(group, hers))
        rig.banners.clear()
        rig.pinged.clear()
        val cancelled = rig.post(Fake.whatsAppGroupLines(group, hers, Fake.Line("Aman", "lab moved to 3pm", 200), postTime = 2_000_000))
        assertTrue(cancelled)
        assertEquals(listOf(group), rig.pinged)
        val banner = rig.banners.single() as Banner.Group
        assertEquals(listOf(group, "Aman", "lab moved to 3pm"), listOf(banner.groupName, banner.senderName, banner.text))
        val inbox = rig.box(Box.INBOX).single()
        assertEquals(listOf("Aman", group, "lab moved to 3pm"), listOf(inbox.senderName, inbox.groupName, inbox.text))
        assertEquals(listOf("see you tonight"), rig.box(Box.VAULT).map { it.text })
        assertTrue(rig.seen().none { "Priya" in it.displayName })
    }

    @Test
    fun `one post with both pings both and keeps them apart`() {
        val rig = Rig(PRIYA.copy(includeGroups = true), COLLEGE)
        rig.post(Fake.whatsAppGroupLines(group, Fake.Line("Aman", "one", 100), Fake.Line("Priya", "two", 200)))
        assertEquals(2, rig.pinged.size)
        assertEquals(setOf(Banner.Group::class, Banner.Private::class), rig.banners.map { it::class }.toSet())
        assertEquals(listOf("one"), rig.box(Box.INBOX).map { it.text })
        assertEquals(listOf("two"), rig.box(Box.VAULT).map { it.text })
        // The same post again says nothing new.
        rig.post(Fake.whatsAppGroupLines(group, Fake.Line("Aman", "one", 100), Fake.Line("Priya", "two", 200)))
        assertEquals(2, rig.pinged.size)
    }

    private fun hidden(rig: Rig, title: String, pkg: String = "com.mybank") = rig.post(
        RawExtractor.extract(Fake.plain(pkg, title, WORDS), redacted = WORDS),
    )

    @Test
    fun `a code Android held back stays in the shade and is not stored`() {
        val rig = Rig(RAHUL, settings = { it.copy(othersMode = OthersMode.TUCK_AWAY) })
        assertFalse(hidden(rig, "MyBank"))
        assertTrue(rig.pinged.isEmpty())
        assertTrue(rig.box(Box.QUIET).isEmpty())
        assertTrue(rig.seen().isEmpty())
    }

    @Test
    fun `with codes on it pings`() {
        val rig = Rig(RAHUL, settings = { it.copy(codesThrough = true) })
        assertFalse(hidden(rig, "Messages", AppNames.GOOGLE_MESSAGES))
        assertEquals(listOf("default"), rig.pinged)
        assertTrue(rig.banners.isEmpty())
    }

    @Test
    fun `the extractor marks only the held back words`() {
        assertTrue(RawExtractor.extract(Fake.dm("Rahul", WORDS), redacted = WORDS).hidden)
        assertFalse(RawExtractor.extract(Fake.dm("Rahul", "hi"), redacted = WORDS).hidden)
        assertFalse(RawExtractor.extract(Fake.dm("Rahul", "hi")).hidden)
    }

    @Test
    fun `a stranger's third message pings and stays in the shade`() {
        val rig = Rig(RAHUL, settings = { it.copy(urgentThrough = true, othersMode = OthersMode.TUCK_AWAY) })
        val lines = (1..3).map { Fake.Line("Zed", "m$it", 999_000L + it) }
        assertTrue(rig.post(Fake.whatsApp("Zed", lines[0])))
        assertTrue(rig.post(Fake.whatsApp("Zed", lines[0], lines[1])))
        assertFalse(rig.post(Fake.whatsApp("Zed", *lines.toTypedArray())))
        assertEquals(listOf("default"), rig.pinged)
        assertTrue(rig.banners.isEmpty())
        assertEquals(3, rig.box(Box.QUIET).size)
    }

    private companion object {
        const val WORDS = "Sensitive notification content hidden"
    }
}
