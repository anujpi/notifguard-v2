package com.anuj.notifguard.core

/** Finds a private contact named in free text: summaries and activity that isn't a message. */
internal class PrivateMentions(contact: Contact, packageName: String) {
    private val handles = contact.handles.filter {
        it.packageName == null || AppNames.samePackage(it.packageName, packageName)
    }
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

    private val words = spoken.map { Regex("(?<![\\p{L}\\p{N}])${Regex.escape(it)}(?![\\p{L}\\p{N}])") }

    fun inText(value: String?): Boolean {
        if (value == null) return false
        val key = TextCleaner.key(value)
        if (ignoresGroups && " @ " in key.substringBefore(": ")) return false
        return words.any { it.containsMatchIn(key) } ||
            number.findAll(key).any { TextCleaner.phone(it.value)?.let { p -> p in phones } == true }
    }

    fun inSummary(raw: RawNotification): Boolean =
        raw.shortcutId in ids ||
            raw.people.any { it.key in ids || it.uri in ids || inText(it.name) } ||
            (listOf(raw.title, raw.bigTitle, raw.conversationTitle, raw.text, raw.bigText, raw.subText, raw.summaryText) +
                raw.textLines).any(::inText)

    /** She is the one doing it: "priya_x liked your photo". */
    fun asActor(raw: RawNotification): Boolean =
        listOf(raw.title, raw.text, raw.bigText).map(TextCleaner::key).any { field ->
            spoken.any { field == it || field.startsWith("$it ") || field.startsWith("$it:") }
        }

    /** Every string that identifies this contact, for scrubbing logs. */
    val needles: List<String>
        get() = (spoken + ids + handles.map { it.value }).filter { it.length > 1 }

    private companion object {
        val number = Regex("\\+?\\d[\\d ()\\-]{5,}\\d")
    }
}
