package com.anuj.notifguard.core

class DefaultNotificationParser : NotificationParser {

    override fun parse(raw: RawNotification): ParsedNotification {
        val missed = isMissedCall(raw)
        return when {
            missed && raw.isGroupSummary && callerOf(raw) == null -> empty(raw, ConversationKind.BUNDLE_SUMMARY)
            missed -> missedCall(raw)
            raw.category == "call" || raw.template?.endsWith("CallStyle") == true -> incomingCall(raw)
            raw.messages.isEmpty() && isNoise(raw) -> empty(raw, ConversationKind.OTHER)
            isBundle(raw) -> empty(raw, ConversationKind.BUNDLE_SUMMARY)
            isConversation(raw) -> conversation(raw)
            else -> empty(raw, ConversationKind.OTHER)
        }
    }

    private fun empty(raw: RawNotification, kind: ConversationKind) =
        ParsedNotification(raw, kind, null, null, emptyList())

    private fun isMissedCall(raw: RawNotification): Boolean {
        if (raw.category == "missed_call") return true
        if (raw.messages.isNotEmpty() || raw.packageName !in AppNames.chat + AppNames.phone) return false
        return isMissedPhrase(raw.title) || isMissedPhrase(raw.text)
    }

    private fun isMissedPhrase(value: String?) =
        TextCleaner.display(value).let { missedPhrase.matches(it) || missedFrom.matches(it) }

    private fun callerName(value: String): String {
        val clean = TextCleaner.display(value)
        return (missedFrom.matchEntire(clean)?.groupValues?.get(1) ?: clean)
            .replace(callCount, "").replace(numberLabel, "").replace(callCount, "")
    }

    private fun callerOf(raw: RawNotification): String? {
        val fields = listOf(raw.title, raw.text).map { callerName(it.orEmpty()) }
        val named = fields.firstOrNull {
            it.isNotEmpty() && !missedPhrase.matches(it) && !callPhrase.matches(it) && !isAppTitle(raw, it)
        }
        return named
            ?: raw.textLines.map(::callerName).distinct().singleOrNull()
            ?: raw.people.singleOrNull()?.name?.let(TextCleaner::display)
    }

    private fun missedCall(raw: RawNotification): ParsedNotification {
        val caller = callerOf(raw)
        val person = raw.people.singleOrNull() ?: caller?.let { RawPerson(it) }
        val label = listOf(raw.title, raw.text).firstOrNull(::isMissedPhrase)
            ?.let(TextCleaner::display) ?: raw.text ?: "Missed call"
        return ParsedNotification(
            raw, ConversationKind.MISSED_CALL, caller, person,
            listOf(ParsedMessage(label, raw.postTime, person)),
        )
    }

    private fun incomingCall(raw: RawNotification): ParsedNotification {
        val caller = callerOf(raw)
        val person = raw.people.firstOrNull() ?: caller?.let { RawPerson(it) }
        return ParsedNotification(raw, ConversationKind.INCOMING_CALL, caller, person, emptyList())
    }

    private fun isAppTitle(raw: RawNotification, title: String) =
        title.equals(AppNames.label(raw.packageName), ignoreCase = true) ||
            (raw.packageName in AppNames.whatsApp && title.equals("WhatsApp", ignoreCase = true))

    private fun isNoise(raw: RawNotification): Boolean {
        if (raw.isOngoing || raw.category in nonChatCategories) return true
        val title = TextCleaner.display(raw.title)
        if (raw.packageName == AppNames.SIGNAL && (title.isEmpty() || isAppTitle(raw, title)) &&
            serviceNoise.containsMatchIn(raw.text.orEmpty())
        ) {
            return true
        }
        if (raw.packageName in AppNames.whatsApp) {
            if (serviceNoise.containsMatchIn(title)) return true
            if ((title.isEmpty() || isAppTitle(raw, title)) && serviceNoise.containsMatchIn(raw.text.orEmpty())) return true
        }
        // A direct message may well talk about likes and posts, so messages are exempt.
        val isDirect = raw.category == "msg" || "direct" in raw.channelId.orEmpty()
        if (raw.packageName == AppNames.INSTAGRAM && !isDirect) {
            return raw.category == "social" ||
                socialChannel.containsMatchIn(raw.channelId.orEmpty()) ||
                socialActivity.containsMatchIn(raw.text.orEmpty())
        }
        return false
    }

    private fun isBundle(raw: RawNotification): Boolean {
        if (raw.messages.isNotEmpty()) return false
        val chatLike = raw.packageName in AppNames.chat || raw.category == "msg" || raw.category == "email"
        if (!chatLike) return false
        if (raw.isGroupSummary) return true
        val title = TextCleaner.display(raw.title)
        return (title.isEmpty() || isAppTitle(raw, title)) &&
            (countText.matches(raw.text.orEmpty().trim()) || raw.textLines.isNotEmpty())
    }

    private fun isConversation(raw: RawNotification): Boolean {
        if (raw.messages.isNotEmpty() || raw.category == "msg" || raw.category == "email") return true
        if (raw.packageName !in AppNames.chat) return false
        val hasTitle = !raw.title.isNullOrBlank() || !raw.conversationTitle.isNullOrBlank()
        return hasTitle && !(raw.text.isNullOrBlank() && raw.bigText.isNullOrBlank())
    }

    private fun conversation(raw: RawNotification): ParsedNotification {
        val instagram = raw.packageName == AppNames.INSTAGRAM
        val whatsApp = raw.packageName in AppNames.whatsApp
        fun name(value: String?): String? {
            var clean = TextCleaner.display(value)
            if (instagram) clean = dropAccount(clean, raw.selfName)
            return clean.ifEmpty { null }
        }

        var title = name(raw.title)
        val received = raw.messages.filter { it.sender != null }
        val conversationTitle = name(raw.conversationTitle).takeUnless { instagram && isOwnAccount(raw, it, received) }
        val last = received.lastOrNull()?.sender
        val lastName = name(last?.name)
        val body = if (raw.messages.isEmpty()) (raw.bigText ?: raw.text).orEmpty() else ""
        // "Snapchat: from Priya": the app is the title and the person is in the text.
        var acted = false
        if (body.isNotEmpty() && title != null && isAppTitle(raw, title)) {
            val actor = actorPhrases.firstNotNullOfOrNull { it.find(TextCleaner.display(body)) }
            actor?.let { name(it.groupValues[1]) }?.let {
                title = it
                acted = true
            }
        }
        val prefix = (if (instagram) usernamePrefix else senderPrefix).find(body)
        val prefixName = prefix?.groupValues?.get(1)?.let(TextCleaner::display)

        val isGroup = when {
            raw.isGroupConversation || raw.shortcutId?.let(groupId::containsMatchIn) == true -> true
            raw.shortcutId?.let(directId::containsMatchIn) == true -> false
            acted || !whatsApp && !instagram -> false
            conversationTitle != null && received.any { differs(it.sender?.name, conversationTitle) } -> true
            whatsApp && title != null && (lastName == null || differs(title, lastName)) ->
                " @ " in title ||
                    (": " in title && (lastName == null || !differs(title.substringAfterLast(": "), lastName)))
            instagram && raw.messages.isEmpty() && prefixName != null ->
                differs(prefixName, conversationTitle ?: title)
            else -> false
        }

        var conversationName = conversationTitle ?: title ?: lastName
        var senderName = lastName
        var text = body
        if (isGroup) {
            val source = conversationTitle ?: title
            var group = source
            if (source != null) {
                val at = source.indexOf(" @ ")
                val colon = source.lastIndexOf(": ")
                when {
                    lastName != null && colon > 0 && !differs(source.substring(colon + 2), lastName) ->
                        group = source.substring(0, colon)
                    lastName != null && at > 0 && !differs(source.substring(0, at), lastName) ->
                        group = source.substring(at + 3)
                    conversationTitle == null && at > 0 -> {
                        group = source.substring(at + 3)
                        senderName = senderName ?: source.substring(0, at)
                    }
                    // A "Name: message" body means the whole title is the group, colons and all.
                    conversationTitle == null && whatsApp && lastName == null && prefix == null && colon > 0 -> {
                        group = source.substring(0, colon)
                        senderName = source.substring(colon + 2)
                    }
                }
            }
            conversationName = group?.let(TextCleaner::display)
            if (prefixName != null && (senderName == null || !differs(prefixName, senderName))) {
                senderName = prefixName
                text = body.substring(prefix.range.last + 1)
            }
        } else if (prefixName != null && !differs(prefixName, conversationName)) {
            text = body.substring(prefix.range.last + 1)
        }

        val sender = last
            ?: if (isGroup) {
                senderName?.let { RawPerson(TextCleaner.display(it)) }
            } else {
                raw.people.singleOrNull() ?: conversationName?.let { RawPerson(it) }
            }
        val messages = if (raw.messages.isNotEmpty()) {
            received.filterNot { raw.cut && it.text == null }.sortedBy { it.time }.map { ParsedMessage(it.text.orEmpty(), it.time, it.sender) }
        } else {
            listOfNotNull(text.takeIf { it.isNotBlank() }?.let { ParsedMessage(it, raw.postTime, sender) })
        }
        return ParsedNotification(
            raw,
            if (isGroup) ConversationKind.GROUP else ConversationKind.DIRECT,
            conversationName, sender, messages,
        )
    }

    private fun differs(a: String?, b: String?) =
        a != null && b != null && TextCleaner.key(a) != TextCleaner.key(b)

    /**
     * With several accounts signed in, Instagram titles a one-to-one chat with the account that received it,
     * "anuj.p" here, and only the sender says who it is. Real groups are flagged as such or have several senders.
     */
    private fun isOwnAccount(raw: RawNotification, title: String?, received: List<RawMessage>): Boolean {
        if (title == null || raw.isGroupConversation || !username.matches(title)) return false
        val sender = received.map { TextCleaner.key(it.sender?.name) }.distinct().singleOrNull() ?: return false
        return sender.isNotEmpty() && sender != TextCleaner.key(title) &&
            TextCleaner.key(raw.title) in setOf(sender, "${TextCleaner.key(title)}: $sender")
    }

    /** Instagram prefixes the receiving account when several are signed in. */
    private fun dropAccount(value: String, selfName: String?): String {
        parenAccount.find(value)?.let { return value.substring(it.range.last + 1) }
        val account = value.substringBefore(": ", "")
        if (account.isEmpty()) return value
        val rest = value.substringAfter(": ")
        val isSelf = TextCleaner.key(account) == TextCleaner.key(selfName)
        // "goa: day 2" is a name; "anuj.p: Goa Trip" has an account in front.
        val isAccount = username.matches(account) && (username.matches(rest) || account.any { it in "._" || it.isDigit() })
        return if (isSelf || isAccount) rest else value
    }

    companion object {
        /**
         * In a language the app can't read, the label can't be told from the caller, so either line of a missed call
         * may name them. Empty when a line is a label it knows.
         */
        internal fun unreadCallers(raw: RawNotification): List<String> {
            val fields = listOfNotNull(raw.title, raw.text).map(TextCleaner::display)
            if (fields.any { missedPhrase.matches(it) || missedFrom.matches(it) }) return emptyList()
            return fields.flatMap { it.split(beside) }.map { it.trim().replace(callCount, "") }.filter { it.isNotEmpty() }
        }

        private val beside = Regex("[,·•]")
        private val missedPhrase = Regex(
            "(\\d+\\s+)?missed\\s+((group\\s+)?(voice|video|audio)\\s+)?calls?(\\s*\\(\\d+\\))?|" +
                "(\\d+\\s+)?(मिस्ड|मिस|छूटी\\s+हुई|छूटा\\s+हुआ)\\s+((ग्रुप|समूह)\\s+)?((वॉइस|वॉयस|वीडियो|विडियो|ऑडियो)\\s+)?" +
                "(कॉल्स|कॉलें|कॉल)(\\s*\\(\\d+\\))?",
            RegexOption.IGNORE_CASE,
        )
        private val missedFrom = Regex(
            "(?:\\d+\\s+)?missed\\s+(?:(?:voice|video|audio)\\s+)?calls?\\s+from\\s+(.+)", RegexOption.IGNORE_CASE,
        )
        private val callCount = Regex("(?<!\\s)\\s*\\(\\d+\\)$")
        private val actorPhrases = listOf(
            Regex("^(?:.*\\b(?:snap|chat|message|photo)s? )?from (.+?)(?<![.!…])[.!…]*$", RegexOption.IGNORE_CASE),
            Regex(
                "^(.{1,40}?) (?:sent |is typing|mentioned you|wants to send|replied to|reacted |tagged you)",
                RegexOption.IGNORE_CASE,
            ),
            Regex("^([^:\\n]{1,40}): "),
        )
        private val callPhrase = Regex(
            "((incoming|ongoing)\\s+)?((group\\s+)?(voice|video|audio)\\s+)?call(ing)?\\W*|incoming|ringing\\W*",
            RegexOption.IGNORE_CASE,
        )
        private val numberLabel = Regex("(?<!\\s)\\s*[,·•]\\s*(mobile|home|work|other|main|मोबाइल|घर|कार्यालय|काम|अन्य|मुख्य)$", RegexOption.IGNORE_CASE)
        private val nonChatCategories = setOf(
            "progress", "service", "transport", "sys", "status", "alarm", "reminder", "event",
            "promo", "recommendation", "err", "navigation",
        )
        private val serviceNoise = Regex(
            "checking for (new )?messages|whatsapp web is|you may have new messages|" +
                "backup (in progress|paused|complete|failed)|backing up|restoring (media|messages)",
            RegexOption.IGNORE_CASE,
        )
        private val socialChannel = Regex("like|comment|follow|post|stor(y|ies)|live|reel", RegexOption.IGNORE_CASE)
        private val socialActivity = Regex(
            "liked your|commented on|commented:|started following|requested to follow|accepted your follow|" +
                "mentioned you in a (comment|post)|tagged you|added to (their|your) story|just posted|is live now",
            RegexOption.IGNORE_CASE,
        )
        private val countText = Regex("\\d+ (new )?messages?( from \\d+ chats)?", RegexOption.IGNORE_CASE)
        private val senderPrefix = Regex("^([^:\\n]{1,40}): ")
        private val usernamePrefix = Regex("^([a-z0-9._]{2,30}): ")
        private val username = Regex("[a-z0-9._]{2,30}")
        /** WhatsApp groups end in @g.us, Telegram gives groups negative ids. */
        private val groupId = Regex("@g\\.us$|^ndid_-")
        /** "@lid" is WhatsApp's id for one person; its digits are not their phone number. */
        private val directId = Regex("@(s\\.whatsapp\\.net|lid)$|^ndid_\\d")
        private val parenAccount = Regex("^\\([^)]+\\):\\s*")
    }
}
