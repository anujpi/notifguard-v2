package com.anuj.notifguard.service

import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ConversationKind
import com.anuj.notifguard.core.IdentityMatcher
import com.anuj.notifguard.core.ParsedNotification
import com.anuj.notifguard.core.RawMessage
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.TextCleaner
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.privateIn
import com.anuj.notifguard.core.touchesPrivate
import com.anuj.notifguard.data.SeenSender

/**
 * Notes the chats he opens and answers from the shade. What was tapped is remembered from when it was posted: Android
 * hands a removed notification back without its messages. On the main thread, like [GuardProcessor].
 */
internal class HabitWatch(
    private val matcher: IdentityMatcher,
    private val note: (chat: SeenSender, answered: Boolean, mark: Long) -> Unit,
) {
    private class Shown(val chat: SeenSender, val mark: Long)

    private val shown = object : LinkedHashMap<String, Shown>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Shown>) = size > 200
    }

    fun posted(parsed: ParsedNotification, contacts: List<Contact>, replay: Boolean) {
        val raw = parsed.raw
        val chat = chat(parsed, contacts)
        if (chat == null) {
            shown.remove(raw.key)
            return
        }
        shown[raw.key] = Shown(chat, parsed.messages.lastOrNull()?.time?.takeIf { it in 1..raw.postTime } ?: raw.postTime)
        // What was in the shade already was answered, if at all, before anyone was looking.
        if (!replay) answered(raw)?.let { note(chat, true, it) }
    }

    fun left(key: String, opened: Boolean) {
        val was = shown.remove(key) ?: return
        if (opened) note(was.chat, false, was.mark)
    }

    /** The chat this is, or null for anything that says nothing about who to pick, and for all that touches somebody private. */
    private fun chat(parsed: ParsedNotification, contacts: List<Contact>): SeenSender? {
        val raw = parsed.raw
        val group = parsed.kind == ConversationKind.GROUP
        if (!group && parsed.kind != ConversationKind.DIRECT) return null
        if (raw.isGroupSummary || raw.hidden || raw.category == "email" || raw.packageName in AppNames.mail) return null
        val name = TextCleaner.display(parsed.conversationName ?: parsed.sender?.name.takeUnless { group })
        if (name.isEmpty()) return null
        if (touchesPrivate(raw, contacts.filter { it.tier == Tier.PRIVATE }.map { it.copy(enabled = true) })) return null
        // A group is known by what is its own, not by who spoke.
        val handles = matcher.handlesFor(parsed).filter {
            !group || it.value == raw.shortcutId || TextCleaner.key(it.value) == TextCleaner.key(name)
        }
        if (handles.isEmpty() || privateIn(raw.packageName, name, group, handles, contacts)) return null
        return SeenSender(0, raw.packageName, name, group, handles, raw.postTime)
    }

    /** When he answered, if the last thing in it is his own and came after somebody else's. */
    private fun answered(raw: RawNotification): Long? {
        fun his(message: RawMessage) = message.sender == null || raw.selfName != null && message.sender?.name == raw.selfName
        val last = raw.messages.lastOrNull()?.takeIf(::his) ?: return null
        val before = raw.messages.getOrNull(raw.messages.size - 2) ?: return null
        return last.time.takeIf { it > before.time && it <= raw.postTime && !raw.messages.all(::his) }
    }
}
