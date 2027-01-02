package com.anuj.notifguard.core

/** Whether [raw] is a private person's or names them, asked widely: what is theirs makes no sound at all. */
fun touchesPrivate(raw: RawNotification, contacts: List<Contact>): Boolean {
    val private = contacts.filter { it.enabled && it.tier == Tier.PRIVATE }.map { it.copy(includeGroups = true) }
    if (private.isEmpty()) return false
    if (DefaultIdentityMatcher().match(DefaultNotificationParser().parse(raw), private) != null) return true
    val words = listOf(raw.title, raw.bigTitle, raw.conversationTitle, raw.text, raw.bigText, raw.subText, raw.summaryText) +
        raw.textLines + raw.people.map { it.name }
    return private.any { contact -> PrivateMentions(contact, raw.packageName).let { words.any(it::inText) } }
}
