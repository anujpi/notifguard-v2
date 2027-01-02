package com.anuj.notifguard.service

import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.RawMessage
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.RawPerson
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.FakeCrypto
import com.anuj.notifguard.overlay.Banner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AuthorsPipelineTest {
    private fun named(id: Long, name: String, tier: Tier) = Contact(
        id = id, name = name, tier = tier, includeGroups = true,
        handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, name)),
    )

    private val zoya = named(0, "Zoya", Tier.PRIVATE)
    private val aman = named(0, "Aman", Tier.PICKED).copy(againAfter = 5)

    private fun post(vararg lines: Pair<String, String>) = RawNotification(
        key = "0|com.whatsapp|1|trek@g.us|1", packageName = AppNames.WHATSAPP, category = "msg", groupKey = "g",
        conversationTitle = "Trek", isGroupConversation = true, shortcutId = "1203@g.us", postTime = 5000,
        title = "Trek", text = lines.last().second,
        messages = lines.mapIndexed { i, (who, what) -> RawMessage(what, 1000L + i, RawPerson(who)) },
    )

    @Test
    fun `each writer has their own rows and banner, and no private words reach the picked one`() {
        val rig = Rig(PRIYA.copy(includeGroups = true), zoya, aman)
        rig.post(post("Priya" to "one", "Zoya" to "two", "Aman" to "three"))
        val ids = runBlocking { rig.repository.contacts.value }.associate { it.name to it.id }
        val vault = rig.box(Box.VAULT).associate { it.text to it.contactId }
        assertEquals(mapOf("one" to ids["Priya Sharma"], "two" to ids["Zoya"]), vault)
        assertEquals(listOf("three" to ids["Aman"]), rig.box(Box.INBOX).map { it.text to it.contactId })
        assertEquals(2, rig.banners.filterIsInstance<Banner.Private>().size)
        val picked = rig.banners.filterIsInstance<Banner.Group>().single()
        assertEquals("three", picked.text)
        assertFalse(picked.toString(), "one" in picked.text || "two" in picked.text)
    }

    @Test
    fun `a picked person heard beside a private one is pinged again if he misses it`() {
        var alarm: Long? = null
        val rig = Rig(PRIYA.copy(includeGroups = true), aman)
        val processor = rig.newProcessor(alarm = { alarm = it })
        rig.post(post("Priya" to "one", "Aman" to "three"), through = processor)
        assertTrue(alarm != null)
    }

    @Test
    fun `a message that got through for trying again is kept as a hash only`() {
        val context = Rig().context
        val crypto = FakeCrypto()
        val kept = KeptUrgentKeys(context, crypto)
        kept.add("0|com.whatsapp|1|911111111111@s.whatsapp.net|1")
        assertTrue("0|com.whatsapp|1|911111111111@s.whatsapp.net|1" in KeptUrgentKeys(context, crypto))
        assertFalse("other" in kept)
        val saved = context.getSharedPreferences("urgent", 0).all.values.joinToString()
        assertFalse(saved, "911111111111" in saved || "whatsapp" in saved)
        repeat(30) { kept.add("k$it") }
        assertEquals(20, context.getSharedPreferences("urgent", 0).getString("keys", "")!!.split(' ').size)
    }

    @Test
    fun `the shade's cheap look at a bundle gives its other chats only`() {
        val shade = FakeShade()
        val summary = post("Zed" to "x").copy(key = "s", isGroupSummary = true)
        listOf(summary, summary.copy(key = "child", isGroupSummary = false), summary.copy(key = "else", isGroupSummary = false, groupKey = "h"))
            .forEach { shade.shown[it.key] = it }
        assertEquals(listOf("child"), shade.siblings(summary).map { it.key })
    }
}
