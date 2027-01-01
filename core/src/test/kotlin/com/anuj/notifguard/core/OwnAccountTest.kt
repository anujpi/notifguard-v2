package com.anuj.notifguard.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Instagram with several accounts signed in: the chat is titled with the owner's own account. */
class OwnAccountTest {
    private val parser = DefaultNotificationParser()
    private val raw = RawJson.decode(
        Json.parseToJsonElement(javaClass.getResource("/samples/instagram_dm_own_account_title.json")!!.readText())
            .jsonObject.getValue("raw").toString(),
    )
    private val friend = Contact(1, "Aarav", handles = listOf(Handle(AppNames.INSTAGRAM, HandleType.NAME, "Aarav Mehta")))

    private fun decide(raw: RawNotification, contact: Contact) =
        DefaultGuardEngine().decide(raw, listOf(contact), GuardSettings())

    private fun check(raw: RawNotification, kind: ConversationKind, name: String) {
        val parsed = parser.parse(raw)
        assertEquals(kind to name, parsed.kind to parsed.conversationName)
    }

    @Test
    fun `a picked person gets a ping and a banner`() {
        val decision = decide(raw, friend)
        assertEquals("picked-direct", decision.reason)
        assertEquals(AlertKind.PICKED, decision.alert)
        assertTrue(decision.showBanner)
        assertEquals(StoreIn.INBOX, decision.storeIn)
        assertEquals(3, decision.newMessages.size)
    }

    @Test
    fun `the private person is hidden`() {
        val decision = decide(raw, friend.copy(tier = Tier.PRIVATE))
        assertEquals("private-direct", decision.reason)
        assertEquals(Shade.CANCEL, decision.shade)
        assertEquals(StoreIn.VAULT, decision.storeIn)
    }

    @Test
    fun `linking offers the person and never the owner's account`() {
        val handles = DefaultIdentityMatcher().handlesFor(parser.parse(raw))
        assertTrue(Handle(AppNames.INSTAGRAM, HandleType.NAME, "Aarav Mehta") in handles)
        assertTrue(Handle(AppNames.INSTAGRAM, HandleType.PERSON_KEY, "60000000001") in handles)
        assertTrue(handles.none { it.value == "dev.rao" })
    }

    @Test
    fun `the same chat without a chat title or without messages`() {
        check(raw.copy(conversationTitle = null), ConversationKind.DIRECT, "Aarav Mehta")
        check(raw.copy(conversationTitle = null, messages = emptyList()), ConversationKind.DIRECT, "Aarav Mehta")
    }

    @Test
    fun `groups stay groups`() {
        check(raw.copy(isGroupConversation = true, conversationTitle = "goa_plan", title = "goa_plan: Aarav Mehta"), ConversationKind.GROUP, "goa_plan")
        check(raw.copy(conversationTitle = "Goa Trip", title = "Goa Trip: Aarav Mehta"), ConversationKind.GROUP, "Goa Trip")
        val two = raw.messages + RawMessage("me too", 4, RawPerson("Kabir"))
        check(raw.copy(conversationTitle = "goa_plan", title = "goa_plan: Kabir", messages = two), ConversationKind.GROUP, "goa_plan")
        check(
            raw.copy(isGroupConversation = true, conversationTitle = "dev.rao: Goa Trip", title = "dev.rao: Goa Trip: Aarav Mehta"),
            ConversationKind.GROUP, "Goa Trip",
        )
        check(raw.copy(isGroupConversation = true, conversationTitle = "goa: day 2", title = "goa: day 2: Aarav Mehta"), ConversationKind.GROUP, "goa: day 2")
    }
}
