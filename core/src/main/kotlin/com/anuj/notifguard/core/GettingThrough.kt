package com.anuj.notifguard.core

/**
 * What lets somebody he didn't pick be heard once: several tries close together, or a one-time code. Each is off until
 * he switches it on. Private people never come this far, nor anybody he switched off.
 */
internal class GettingThrough(private val deduper: MessageDeduper) {

    /** Stays in the shade; [ping] when this post is what is worth hearing. */
    class Through(val reason: String, val ping: Boolean)

    private class Tries {
        val messages = ArrayList<Long>()
        val calls = ArrayList<Long>()
        var pingedAt: Long? = null
    }

    private val tries = object : LinkedHashMap<String, Tries>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Tries>) = size > CHATS
    }

    /**
     * @param said what the notification holds that a private person didn't write.
     * @param fresh the part of [said] not seen before.
     */
    fun judge(parsed: ParsedNotification, said: List<ParsedMessage>, fresh: List<ParsedMessage>, settings: GuardSettings): Through? {
        if (parsed.raw.importance < 3) return null
        val urgent = if (settings.urgentThrough) urgent(parsed, fresh) else null
        val found = listOfNotNull(if (settings.codesThrough) code(parsed, said, fresh) else null, urgent)
        return found.firstOrNull { it.ping } ?: found.firstOrNull()
    }

    private fun code(parsed: ParsedNotification, said: List<ParsedMessage>, fresh: List<ParsedMessage>): Through? {
        if (parsed.kind != ConversationKind.OTHER) {
            if (said.none { OneTimeCode.isIn(it.text) }) return null
            return Through("through-code", fresh.any { OneTimeCode.isIn(it.text) })
        }
        val raw = parsed.raw
        val shown = shown(raw)
        if (!OneTimeCode.isIn(shown)) return null
        return Through("through-code", deduper.isNew("code|${raw.packageName}|$shown", raw.postTime, REPEAT))
    }

    /** Whether a code is there to be read, heard before or not. */
    fun holdsCode(parsed: ParsedNotification, said: List<ParsedMessage>): Boolean =
        if (parsed.kind == ConversationKind.OTHER) OneTimeCode.isIn(shown(parsed.raw)) else said.any { OneTimeCode.isIn(it.text) }

    private fun shown(raw: RawNotification) = (listOfNotNull(raw.title, raw.bigText ?: raw.text) + raw.textLines).joinToString("\n")

    /** A channel, a broadcast list or a business that texts under a sender header such as "VM-HDFCBK". */
    private fun massSender(parsed: ParsedNotification): Boolean {
        val raw = parsed.raw
        val ids = listOfNotNull(raw.shortcutId, raw.tag) + raw.people.mapNotNull { it.key }
        if (ids.any { "@newsletter" in it || "@broadcast" in it }) return true
        return raw.packageName in AppNames.sms && header.matches(TextCleaner.display(parsed.conversationName ?: raw.title))
    }

    /** One-to-one chats and calls only. Quiet after a ping, so that one person can't keep ringing. */
    private fun urgent(parsed: ParsedNotification, fresh: List<ParsedMessage>): Through? {
        val raw = parsed.raw
        val call = parsed.kind == ConversationKind.MISSED_CALL
        if (!call && (parsed.kind != ConversationKind.DIRECT || raw.packageName in AppNames.mail)) return null
        if (massSender(parsed)) return null
        val name = parsed.conversationName
        // Several callers in one notification are not one person trying again.
        if (call && name == null) return null
        val app = if (raw.packageName in AppNames.phone) "phone" else raw.packageName
        val who = name?.let { TextCleaner.phone(it) ?: TextCleaner.key(it) } ?: raw.shortcutId ?: raw.key
        val chat = tries.getOrPut("$app|$who") { Tries() }
        val now = raw.postTime
        chat.pingedAt?.let { if (now - it < COOL) return Through("through-urgent", false) }
        if (fresh.isEmpty()) return null
        val times = if (call) chat.calls else chat.messages
        val window = if (call) CALL_WINDOW else MESSAGE_WINDOW
        times.removeAll { now - it > window }
        val enough = if (call) {
            // The dialer may post one call twice, a moment apart.
            if (times.none { now - it < SAME_CALL }) times += now
            times.size >= 2 || fresh.any { counted(it.text) >= 2 }
        } else {
            times += fresh.map { if (it.time > 0) it.time else now }.filter { now - it <= window }
            times.size >= 3
        }
        while (times.size > 5) times.removeAt(0)
        if (!enough) return null
        chat.pingedAt = now
        chat.messages.clear()
        chat.calls.clear()
        return Through("through-urgent", true)
    }

    /** How many calls "2 missed calls" or "Missed call (2)" stands for. */
    private fun counted(label: String): Int =
        callCount.find(label)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] }.toInt() } ?: 1

    private companion object {
        const val CHATS = 200
        const val MESSAGE_WINDOW = 5 * 60 * 1000L
        const val CALL_WINDOW = 10 * 60 * 1000L
        const val COOL = 15 * 60 * 1000L
        const val SAME_CALL = 30 * 1000L
        const val REPEAT = 10 * 60 * 1000L
        val header = Regex("[A-Z]{2}-[A-Z0-9]{3,11}(-[A-Z])?")
        val callCount = Regex("^(\\d{1,2})\\s|\\((\\d{1,2})\\)\\s*$")
    }
}
