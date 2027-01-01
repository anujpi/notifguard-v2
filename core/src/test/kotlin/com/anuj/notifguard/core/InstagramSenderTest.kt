package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A private person on Instagram is known by their account number, whatever the notification calls them. */
class InstagramSenderTest {
    private val log = "com.instagram.android.igns.logging"
    private val own = Handle(AppNames.INSTAGRAM, HandleType.NAME, "Aarav Mehta")
    private val account = Handle(AppNames.INSTAGRAM, HandleType.PERSON_KEY, "60000000001")
    private val private = Contact(1, "A", tier = Tier.PRIVATE, handles = listOf(own, account))

    private fun post(title: String?, text: String, sender: String = "60000000001", category: String? = "msg") = RawNotification(
        key = "0|${AppNames.INSTAGRAM}|64278|direct|50000000001;thread_id:340282366841710300000000000000000000001|10352",
        packageName = AppNames.INSTAGRAM, category = category, title = title, text = text,
        groupKey = "0|${AppNames.INSTAGRAM}|g:-398890602-ig_direct-direct-50000000001;thread_id:340282366841710300000000000000000000001",
        extras = mapOf("$log.sender_id" to sender, "$log.intended_recipient_id" to "50000000001"),
    )

    private fun decide(raw: RawNotification) = DefaultGuardEngine().decide(raw, listOf(private), GuardSettings())

    @Test
    fun `hidden under a username, with no name, as a count and as activity`() {
        listOf(
            post("aarav.m_07", "hey"),
            post("dev.rao", "sent you a reel"),
            post(null, "New message"),
            post("Instagram", "1 new message"),
            post("Instagram", "aarav.m_07 liked your story", category = "social"),
        ).forEach { assertEquals(it.toString(), Shade.CANCEL, decide(it).shade) }
    }

    @Test
    fun `other accounts and the owner's own are left alone`() {
        assertEquals("silenced", decide(post("kabir", "hey", sender = "60000000002")).reason)
        assertEquals(null, post("kabir", "hey", sender = "50000000001").instagramSender)
        assertEquals(null, post("kabir", "hey", sender = "null").instagramSender)
        assertEquals(null, post("kabir", "hey").copy(packageName = AppNames.WHATSAPP).instagramSender)
    }

    @Test
    fun `in someone else's group they are left alone unless groups count too`() {
        val raw = post("goa: aarav.m_07", "hey").copy(
            isGroupConversation = true, conversationTitle = "goa", messages = listOf(RawMessage("hey", 1, RawPerson("aarav.m_07"))),
        )
        assertEquals(Shade.KEEP, decide(raw).shade)
        assertEquals(Shade.CANCEL, DefaultGuardEngine().decide(raw, listOf(private.copy(includeGroups = true)), GuardSettings()).shade)
    }

    @Test
    fun `posting something is activity too`() {
        val raw = post("Instagram", "Aarav Mehta just posted a photo", sender = "0", category = "social")
        assertEquals("private-activity", decide(raw).reason)
    }

    @Test
    fun `the log keeps no account or chat numbers`() {
        val safe = DefaultGuardEngine().redactForLog(post("aarav.m_07", "hey"), listOf(private)).toString()
        listOf("50000000001", "60000000001", "3402823668417103").forEach { assertFalse(safe, it in safe) }
        assertTrue(safe, "64278" in safe)
    }
}
