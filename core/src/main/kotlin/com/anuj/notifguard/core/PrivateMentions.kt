package com.anuj.notifguard.core

/** Finds a contact named in free text: summaries and activity that isn't a message. */
internal class PrivateMentions(private val contact: Contact, private val packageName: String) {
    private val handles = contact.handles.filter { AppNames.handleApplies(it, packageName, contact.tier) }
    private val spoken = (
        handles.filter { it.type == HandleType.NAME || it.type == HandleType.USERNAME }.map { it.value } + contact.name
        ).map { TextCleaner.key(it.removePrefix("@")) }.filter { it.isNotEmpty() }.distinct()
    private val phones = handles.filter { it.type == HandleType.PHONE || it.type == HandleType.NAME }
        .mapNotNull { TextCleaner.phone(it.value) }.toSet()
    private val ids = handles.filter {
        it.type == HandleType.SHORTCUT_ID || it.type == HandleType.PERSON_KEY || it.type == HandleType.CONTACT_URI
    }.map { it.value }

    /** Whether group chatter from this contact is left alone. */
    private val ignoresGroups = contact.kind == ContactKind.PERSON && !contact.includeGroups

    private val words by lazy { spoken.map { Regex("(?<![\\p{L}\\p{M}\\p{N}])${Regex.escape(it)}(?![\\p{L}\\p{M}\\p{N}])") } }
    private val usernames = handles.filter { it.type == HandleType.USERNAME }
        .map { TextCleaner.key(it.value.removePrefix("@")) }.toSet()

    /** Broad search, for scrubbing logs only: a word of someone's text is enough. */

    fun inText(value: String?): Boolean {
        if (value == null) return false
        val key = TextCleaner.key(value).replace(hiddenId, "")
        if (ignoresGroups && " @ " in key.substringBefore(": ")) return false
        return words.any { it.containsMatchIn(key) } ||
            number.findAll(key).any { TextCleaner.phone(it.value)?.let { p -> p in phones } == true }
    }

    /** Their number is among the ones the phone's contacts hold for [person]. */
    fun hasNumber(person: RawPerson): Boolean = person.phones.any { TextCleaner.phone(it) in phones }

    /** Strict: they are the chat or the sender, compared whole. Text others wrote is not searched. */
    private fun names(value: String?): Boolean {
        val segments = TextCleaner.key(value).split(": ")
        val head = segments.first()
        if (" @ " in head) {
            return when {
                contact.kind == ContactKind.GROUP -> isThem(head.substringAfter(" @ "))
                ignoresGroups -> false
                else -> isThem(head.substringBefore(" @ "))
            }
        }
        // "account: sender: text" on Instagram, "Group: sender: text" elsewhere.
        val inner = segments.getOrNull(1)?.takeIf {
            packageName == AppNames.INSTAGRAM || (!ignoresGroups && segments.size > 2)
        }
        return isThem(head) || (inner != null && isThem(inner))
    }

    private fun isThem(part: String): Boolean =
        part in spoken || TextCleaner.phone(part)?.let { it in phones } == true ||
            fromPhrase.find(part)?.groupValues?.get(1) in spoken ||
            spoken.any { name ->
                part.startsWith("$name ") &&
                    (name in usernames || packageName == AppNames.GMAIL || activity.matchesAt(part, name.length + 1))
            } ||
            usernames.any { part.startsWith("$it,") }

    fun inSummary(raw: RawNotification): Boolean =
        raw.shortcutId in ids || raw.instagramSender in ids ||
            raw.people.any { it.key in ids || it.uri in ids || names(it.name) || hasNumber(it) } ||
            (listOf(raw.title, raw.bigTitle, raw.conversationTitle, raw.text, raw.bigText, raw.subText, raw.summaryText) +
                raw.textLines).any { field -> field.orEmpty().lines().any(::names) }

    /** She is the one doing it: "priya_x liked your photo". */
    fun asActor(raw: RawNotification): Boolean = raw.instagramSender in ids || listOf(raw.title, raw.text, raw.bigText).any(::names)

    /** Every string that identifies this contact, for scrubbing logs. */
    val needles: List<String>
        get() = (spoken + ids + handles.map { it.value }).filter { it.length > 1 }

    private companion object {
        /** WhatsApp's id for one person. Its digits are not a phone number. */
        val hiddenId = Regex("(?<!\\d)\\d+(:\\d+)?@lid")
        val number = Regex("\\+?\\d[\\d ()\\-]{5,}\\d")
        val fromPhrase = Regex("^(?:.*\\b(?:snap|chat|message|photo|call)s? )?from (.+?)(?<![.!…])[.!…]*$")
        val activity = Regex(
            "(?:and |sent |reacted|liked |mentioned |replied |shared |started |wants |requested |tagged |added |" +
                "commented|posted |followed |just |recently |invited |accepted |is (?:typing|live|calling|now|going)).*",
        )
    }
}
