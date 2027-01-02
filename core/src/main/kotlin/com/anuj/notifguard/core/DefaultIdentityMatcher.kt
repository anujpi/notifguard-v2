package com.anuj.notifguard.core

class DefaultIdentityMatcher : IdentityMatcher {

    /** Everything a notification says about one party. */
    private class Identity(
        val shortcutId: String?,
        persons: List<RawPerson>,
        names: List<String?>,
        instagram: String? = null,
    ) {
        val keys = (persons.mapNotNull { it.key } + listOfNotNull(instagram)).toSet()
        val uris = persons.mapNotNull { it.uri }.toSet()
        private val allNames = (names + persons.map { it.name }).filterNotNull()
        val names = allNames.map(TextCleaner::key).filter { it.isNotEmpty() }.toSet()
        val phones = (
            allNames.mapNotNull(TextCleaner::phone) +
                uris.filter { it.startsWith("tel:") }.mapNotNull(TextCleaner::phone) +
                (keys + listOfNotNull(shortcutId)).mapNotNull(TextCleaner::jidPhone)
            ).toSet()

        /** Looked up in the phone's contacts, not sent by the app: good for matching, never offered as a link. */
        private val contactPhones = persons.flatMap { it.phones }.mapNotNull(TextCleaner::phone).toSet()

        private fun hasPhone(value: String) =
            TextCleaner.phone(value)?.let { it in phones || it in contactPhones } == true

        /** The name was given by whoever wrote, not by the phone's contacts. */
        val selfNamed = allNames.isNotEmpty() && allNames.all { it.trimStart().startsWith("~") }

        /** Whether [linked] has an id of a kind that is here too, and it is a different one. */
        fun another(linked: List<Handle>): Boolean {
            // WhatsApp moves chats from ids with a number to ids without one: two of a different make say nothing.
            fun make(id: String) = id.substringAfter('@', "") to id.all(Char::isDigit)
            fun differs(type: HandleType, here: Set<String>): Boolean {
                val makes = here.map(::make)
                val own = linked.filter { it.type == type }.map { it.value }
                return own.none { it in here } && own.any { make(it) in makes }
            }
            return differs(HandleType.SHORTCUT_ID, setOfNotNull(shortcutId)) || differs(HandleType.PERSON_KEY, keys)
        }

        fun has(handle: Handle): Boolean {
            val value = handle.value
            return when (handle.type) {
                HandleType.SHORTCUT_ID -> value == shortcutId
                HandleType.PERSON_KEY -> value in keys
                HandleType.CONTACT_URI -> value in uris
                HandleType.PHONE -> hasPhone(value)
                HandleType.USERNAME -> TextCleaner.key(value.removePrefix("@")) in names
                HandleType.NAME -> TextCleaner.key(value) in names || hasPhone(value)
            }
        }
    }

    override fun match(parsed: ParsedNotification, contacts: List<Contact>): Match? {
        val known = AppNames.namesPeople(parsed.raw.packageName, contacts, parsed.raw.doubted)
        val found = among(parsed, contacts.filter { it.enabled }, known)
        if (found?.contact?.tier != Tier.PRIVATE || contacts.none { it.resting }) return found
        // A mode changes nothing for a private person: what went to somebody resting doesn't become theirs.
        val before = among(parsed, contacts.mapNotNull { if (it.resting) it.copy(enabled = true) else it.takeIf { c -> c.enabled } }, known)
        return found.takeIf { before?.contact?.tier == Tier.PRIVATE }
    }

    private fun among(parsed: ParsedNotification, enabled: List<Contact>, known: Boolean): Match? {
        if (parsed.kind == ConversationKind.BUNDLE_SUMMARY) return null
        val people = enabled.filter { it.kind == ContactKind.PERSON }
        if (parsed.kind != ConversationKind.GROUP) {
            return best(people, parsed.raw, party(parsed), inGroup = false, known)
        }
        val certain = parsed.raw.isGroupConversation || parsed.raw.shortcutId.orEmpty().let { it.endsWith("@g.us") || it.startsWith("ndid_-") }
        if (!certain) {
            // Only guessed to be a group. A chat titled with the private person's name may well be theirs.
            val private = people.filter { it.tier == Tier.PRIVATE }
            best(private, parsed.raw, group(parsed), inGroup = false, known)?.let { return it }
        }
        // The app posts a group's unread messages again with each new one, so hers are still there when somebody else wrote last.
        val hidden = people.filter { it.tier == Tier.PRIVATE && it.includeGroups }
        if (hidden.isNotEmpty()) parsed.raw.messages.mapNotNull { it.sender }.distinct().forEach { sender ->
            best(hidden, parsed.raw, Identity(null, listOf(sender), emptyList()), inGroup = true, known)?.let { return it }
        }
        val inside = best(people, parsed.raw, speaker(parsed), inGroup = true, known)
        if (inside != null && inside.contact.tier == Tier.PRIVATE && inside.contact.includeGroups) return inside
        return best(enabled.filter { it.kind == ContactKind.GROUP }, parsed.raw, group(parsed), inGroup = false, known)
            ?: inside?.takeIf { it.contact.tier == Tier.PICKED }
    }

    private fun best(contacts: List<Contact>, raw: RawNotification, identity: Identity, inGroup: Boolean, known: Boolean): Match? {
        var found: Match? = null
        for (contact in contacts) {
            // A private contact's own name always counts: over-hiding beats leaking.
            val handles = if (contact.tier == Tier.PRIVATE || contact.handles.isEmpty()) {
                contact.handles + Handle(null, HandleType.NAME, contact.name)
            } else {
                contact.handles
            }
            val matched = handles
                .filter { AppNames.handleApplies(it, raw.packageName, contact.tier, raw.doubted) }
                .filter(identity::has)
            val stranger = matched.isNotEmpty() && matched.all { it.type in NAMES } && identity.another(contact.handles.filter { it.packageName == raw.packageName })
            // WhatsApp puts "~" before a name people gave themselves. With another id too, it isn't theirs.
            if (stranger && inGroup && identity.selfNamed) continue
            val sure = matched.filter { known || it.packageName != null || it.type !in SHOWN }
            // A name anybody can write is not enough to speak up for somebody, but it is enough to hide them.
            val nameOnly = sure.isEmpty()
            val via = (if (nameOnly && contact.tier == Tier.PRIVATE) matched else sure).minOfOrNull { it.type } ?: continue
            val current = found
            if (current == null || via < current.via ||
                (via == current.via && contact.tier == Tier.PRIVATE && current.contact.tier != Tier.PRIVATE)
            ) {
                found = Match(contact, via, inGroup, nameOnly, stranger)
            }
        }
        return found
    }

    /** The other side of a one-to-one notification. */
    private fun party(parsed: ParsedNotification): Identity {
        val raw = parsed.raw
        val self = TextCleaner.key(raw.selfName)
        val persons = (raw.people + raw.messages.mapNotNull { it.sender } + listOfNotNull(parsed.sender))
            .filter { it.name == null || TextCleaner.key(it.name) != self }
        val names = buildList {
            add(parsed.conversationName)
            if (parsed.kind == ConversationKind.MISSED_CALL) {
                addAll(DefaultNotificationParser.unreadCallers(raw))
                raw.textLines.forEach { add(it.substringBefore(',').replace(callCount, "")) }
                // "2 missed calls: Mom, Priya": every caller counts. One caller may have "and" in their name.
                val fields = listOfNotNull(raw.title, raw.text)
                if (fields.any(severalCalls::containsMatchIn)) {
                    (fields + raw.textLines).forEach { field ->
                        field.split(callerList).forEach { add(it.replace(callCount, "")) }
                    }
                }
            }
        }
        return Identity(raw.shortcutId, persons, names, raw.instagramSender)
    }

    private fun speaker(parsed: ParsedNotification): Identity {
        val sender = parsed.sender ?: return Identity(null, emptyList(), emptyList(), parsed.raw.instagramSender)
        val listed = parsed.raw.people.filter { TextCleaner.key(it.name) == TextCleaner.key(sender.name) }
        return Identity(null, listed + sender, emptyList(), parsed.raw.instagramSender)
    }

    private fun group(parsed: ParsedNotification) =
        Identity(parsed.raw.shortcutId, emptyList(), listOf(parsed.conversationName))

    override fun handlesFor(parsed: ParsedNotification): List<Handle> {
        if (parsed.kind == ConversationKind.BUNDLE_SUMMARY) return emptyList()
        val found = if (parsed.kind == ConversationKind.GROUP) {
            handles(parsed, group(parsed)) + handles(parsed, speaker(parsed))
        } else {
            handles(parsed, party(parsed))
        }
        return found.distinct().sortedBy { it.type }
    }

    private fun handles(parsed: ParsedNotification, identity: Identity): List<Handle> {
        val packageName = parsed.raw.packageName
        fun handle(type: HandleType, value: String) = Handle(packageName, type, value)
        val shownNames = listOfNotNull(
            parsed.conversationName.takeIf { TextCleaner.key(it) in identity.names },
            parsed.sender?.name.takeIf { TextCleaner.key(it) in identity.names },
        ).map(TextCleaner::display).distinctBy(TextCleaner::key).filter { TextCleaner.phone(it) == null }
        return buildList {
            identity.shortcutId?.let { add(handle(HandleType.SHORTCUT_ID, it)) }
            identity.keys.forEach { add(handle(HandleType.PERSON_KEY, it)) }
            identity.uris.filterNot { it.startsWith("tel:") }.forEach { add(handle(HandleType.CONTACT_URI, it)) }
            identity.phones.forEach { add(handle(HandleType.PHONE, it)) }
            shownNames.forEach {
                val isUsername = packageName == AppNames.INSTAGRAM && username.matches(it)
                add(handle(if (isUsername) HandleType.USERNAME else HandleType.NAME, it))
            }
        }
    }

    private companion object {
        /** What anybody can call themselves. */
        val NAMES = setOf(HandleType.NAME, HandleType.USERNAME)
        val SHOWN = setOf(HandleType.NAME, HandleType.USERNAME, HandleType.PHONE)
        val username = Regex("[a-z0-9._]{2,30}")
        val severalCalls = Regex("(?<!\\d)\\d+\\s+(missed|मिस|छूटी)|missed\\s+(\\w+\\s+)?calls", RegexOption.IGNORE_CASE)
        val callerList = Regex(",\\s*|(?<!\\s)\\s+(?:and|&|और)\\s+")
        val callCount = Regex("(?<!\\s)\\s*\\(\\d+\\)\\s*$")
    }
}
