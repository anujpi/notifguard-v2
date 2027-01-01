package com.anuj.notifguard.core

import com.anuj.notifguard.core.ConversationKind.BUNDLE_SUMMARY
import com.anuj.notifguard.core.ConversationKind.DIRECT
import com.anuj.notifguard.core.ConversationKind.GROUP
import com.anuj.notifguard.core.ConversationKind.INCOMING_CALL
import com.anuj.notifguard.core.ConversationKind.MISSED_CALL
import com.anuj.notifguard.core.ConversationKind.OTHER
import com.anuj.notifguard.core.Samples.GANG_JID
import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultNotificationParserTest {
    private val parser = DefaultNotificationParser()

    private fun check(
        raw: RawNotification,
        kind: ConversationKind,
        name: String?,
        sender: String? = name,
        text: String? = null,
    ) {
        val parsed = parser.parse(raw)
        val label = "${raw.title} / ${raw.text}"
        assertEquals(label, kind, parsed.kind)
        assertEquals(label, name, parsed.conversationName)
        assertEquals(label, sender, parsed.sender?.name)
        if (text != null) assertEquals(label, text, parsed.latestText)
    }

    @Test
    fun `whatsapp direct chats`() {
        check(Samples.waDm(), DIRECT, "Rahul", text = "hey")
        check(Samples.waDm(title = "Rahul (2 messages)"), DIRECT, "Rahul")
        check(Samples.waDm(name = "+91 98765 43210"), DIRECT, "+91 98765 43210")
        check(Samples.waPlain("Rahul", "hey"), DIRECT, "Rahul", text = "hey")
        check(Samples.waPlain("Rahul (2 messages)", "Note: bring it"), DIRECT, "Rahul", text = "Note: bring it")
    }

    @Test
    fun `whatsapp groups`() {
        val gang = "College Gang"
        check(Samples.waGroup(), GROUP, gang, "Rahul", "class cancelled")
        check(Samples.waGroup().copy(conversationTitle = "College Gang (3 messages)"), GROUP, gang, "Rahul")
        check(Samples.waGroup().copy(conversationTitle = null), GROUP, gang, "Rahul")
        check(Samples.waGroup(title = "Rahul @ College Gang").copy(conversationTitle = null), GROUP, gang, "Rahul")
        check(Samples.waPlain("College Gang: Rahul", "hi"), GROUP, gang, "Rahul", "hi")
        check(Samples.waPlain("Rahul @ College Gang", "hi"), GROUP, gang, "Rahul", "hi")
        check(Samples.waPlain("College Gang", "Rahul: hi", GANG_JID), GROUP, gang, "Rahul", "hi")
    }

    @Test
    fun `colons in a group name survive`() {
        check(Samples.waGroup(group = "CS: Batch A"), GROUP, "CS: Batch A", "Rahul")
        check(Samples.waGroup(group = "CS: Batch A").copy(conversationTitle = null), GROUP, "CS: Batch A", "Rahul")
        check(Samples.waPlain("CS: Batch A", "Rahul: hi", GANG_JID), GROUP, "CS: Batch A", "Rahul", "hi")
    }

    @Test
    fun `own messages are dropped and the rest sorted`() {
        val raw = Samples.waGroup().copy(
            messages = listOf(Samples.msg("Aman", "second", 20), Samples.msg("Rahul", "first", 10), Samples.msg(null, "mine", 30)),
        )
        assertEquals(listOf("first", "second"), parser.parse(raw).messages.map { it.text })
    }

    @Test
    fun `instagram direct chats`() {
        check(Samples.igDm(), DIRECT, "rahul_x", text = "yo")
        check(Samples.igDm(title = "(anuj.p): rahul_x"), DIRECT, "rahul_x")
        check(Samples.igDm(title = "anuj.p: rahul_x", self = "anuj.p"), DIRECT, "rahul_x")
        check(Samples.igDm(title = "anuj.p: rahul_x"), DIRECT, "rahul_x")
        check(Samples.igDm(text = "rahul_x: hey"), DIRECT, "rahul_x", text = "hey")
    }

    @Test
    fun `instagram groups`() {
        check(Samples.igGroup(), GROUP, "Goa Trip 🌴", "rahul_x", "where are you")
        check(
            Samples.igDm(title = "Goa Trip 🌴").copy(
                conversationTitle = "Goa Trip 🌴", messages = listOf(Samples.msg("rahul_x", "where")),
            ),
            GROUP, "Goa Trip 🌴", "rahul_x", "where",
        )
        check(Samples.igGroup().copy(title = "(anuj.p): Goa Trip 🌴"), GROUP, "Goa Trip 🌴", "rahul_x")
    }

    @Test
    fun `instagram activity is not a conversation`() {
        check(Samples.igLike(), OTHER, null)
        check(Samples.igDm(title = "Instagram", text = "rahul_x started following you.").copy(category = null, channelId = null), OTHER, null)
        check(Samples.igDm(title = "New post").copy(category = null, channelId = "ig_posts"), OTHER, null)
        check(Samples.igDm(text = "who liked your story?"), DIRECT, "rahul_x")
    }

    @Test
    fun `bundle summaries`() {
        check(Samples.waSummary("Rahul @ College Gang: hi", "Mom: call me"), BUNDLE_SUMMARY, null)
        check(Samples.waSummary(text = "5 messages from 2 chats"), BUNDLE_SUMMARY, null)
        check(Samples.waSummary("Mom: call me").copy(isGroupSummary = false), BUNDLE_SUMMARY, null)
    }

    @Test
    fun `a summary carrying MessagingStyle messages is a real chat`() {
        check(Samples.waDm().copy(isGroupSummary = true), DIRECT, "Rahul")
    }

    @Test
    fun `whatsapp service noise`() {
        check(Samples.waPlain("WhatsApp", "Checking for new messages"), OTHER, null)
        check(Samples.waPlain("WhatsApp Web is currently active", "Tap for more info"), OTHER, null)
        check(Samples.waPlain("Backup in progress", "45%"), OTHER, null)
        check(Samples.waPlain("Rahul", "is the backup in progress?"), DIRECT, "Rahul")
    }

    @Test
    fun calls() {
        check(Samples.waCall(), INCOMING_CALL, "Mom")
        check(Samples.ringing(), INCOMING_CALL, "+91 98765 43210")
        check(
            Samples.ringing().copy(category = null, template = "android.app.Notification\$CallStyle", title = "Mom"),
            INCOMING_CALL, "Mom",
        )
    }

    @Test
    fun `missed calls`() {
        check(Samples.waCall(missed = true), MISSED_CALL, "Mom", text = "Missed voice call")
        check(Samples.waPlain("Mom", "2 missed voice calls"), MISSED_CALL, "Mom", text = "2 missed voice calls")
        check(Samples.waPlain("Missed video call", "Mom"), MISSED_CALL, "Mom")
        check(Samples.missedCall("Mom"), MISSED_CALL, "Mom", text = "Missed call")
        check(Samples.missedCall("Mom, Mobile"), MISSED_CALL, "Mom")
        check(Samples.missedCall("+91 98765 43210"), MISSED_CALL, "+91 98765 43210")
        check(Samples.missedCall("Missed call", title = "Mom"), MISSED_CALL, "Mom")
        check(Samples.missedCall("", title = "2 missed calls").copy(textLines = listOf("Mom", "Mom")), MISSED_CALL, "Mom")
        check(Samples.missedCall("", title = "2 missed calls").copy(textLines = listOf("Mom", "Rahul")), MISSED_CALL, null)
    }

    @Test
    fun `sms and email`() {
        check(Samples.app(AppNames.SAMSUNG_MESSAGES, "Mom", "call me", "msg"), DIRECT, "Mom", text = "call me")
        check(Samples.app(AppNames.GMAIL, "Aman", "Notes", "email"), DIRECT, "Aman")
    }

    @Test
    fun `unknown apps are never conversations`() {
        check(Samples.app(title = "Rahul", text = "sent money"), OTHER, null)
        check(Samples.app(title = "Missed call", text = "Mom"), OTHER, null)
    }

    @Test
    fun `missing fields do not crash`() {
        check(RawNotification("k", Samples.WA), OTHER, null)
        check(RawNotification("k", Samples.WA, category = "msg"), DIRECT, null)
        check(RawNotification("k", Samples.DIALER, category = "missed_call"), MISSED_CALL, null)
        check(RawNotification("k", Samples.IG, category = "call"), INCOMING_CALL, null)
    }
}
