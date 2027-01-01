package com.anuj.notifguard.core

/** Removes a private contact from a notification while keeping its shape for debugging. */
internal class Redactor(needles: List<String>) {
    private val pattern = needles.distinct().sortedByDescending { it.length }
        .takeIf { it.isNotEmpty() }
        ?.let { list -> Regex(list.joinToString("|", transform = Regex::escape), RegexOption.IGNORE_CASE) }

    private fun scrub(value: String): String = pattern?.replace(value, HIDDEN) ?: value

    /** Account and chat numbers say who it is as surely as a name; an app's own short ids may stay. */
    private fun ids(value: String) = scrub(value).replace(longNumber) { "x".repeat(it.value.length) }

    private fun mask(value: String): String =
        String(CharArray(value.length) { if (value[it].isLetterOrDigit() || value[it].isSurrogate()) 'x' else value[it] })

    /** "Name: message" keeps its layout; anything else is masked outright. */
    private fun line(value: String): String =
        if (": " in value) "${scrub(value.substringBefore(": "))}: ${mask(value.substringAfter(": "))}"
        else mask(value)

    private val hidden = RawPerson(HIDDEN)

    fun all(raw: RawNotification) = raw.copy(
        key = ids(raw.key),
        tag = raw.tag?.let { HIDDEN },
        shortcutId = raw.shortcutId?.let { HIDDEN },
        groupKey = raw.groupKey?.let(::ids),
        channelId = raw.channelId?.let(::scrub),
        title = raw.title?.let { HIDDEN },
        bigTitle = raw.bigTitle?.let { HIDDEN },
        conversationTitle = raw.conversationTitle?.let { HIDDEN },
        text = raw.text?.let(::mask),
        bigText = raw.bigText?.let(::mask),
        subText = raw.subText?.let(::mask),
        summaryText = raw.summaryText?.let(::mask),
        textLines = raw.textLines.map(::mask),
        messages = raw.messages.map { it.copy(text = it.text?.let(::mask), sender = it.sender?.let { hidden }) },
        people = raw.people.map { hidden },
        extras = raw.extras.mapValues { mask(it.value) },
    )

    /** Looked-up numbers stay out of the log, all but their last two digits: enough to see the lookup worked. */
    fun withoutNumbers(raw: RawNotification): RawNotification {
        fun RawPerson.masked() =
            if (phones.isEmpty()) this else copy(phones = phones.map { "x".repeat((it.length - 2).coerceAtLeast(0)) + it.takeLast(2) })
        return raw.copy(
            people = raw.people.map { it.masked() },
            messages = raw.messages.map { it.copy(sender = it.sender?.masked()) },
        )
    }

    fun partial(
        raw: RawNotification,
        summary: Boolean,
        isHer: (RawPerson) -> Boolean,
        namesHer: (String?) -> Boolean,
    ): RawNotification {
        // Android repeats the newest message outside the list of messages.
        val newestHers = (raw.messages.lastOrNull()?.sender ?: raw.people.singleOrNull())?.let(isHer) == true
        fun field(value: String?) = if (value != null && summary && namesHer(value)) line(value) else value
        fun words(value: String?) = if (value != null && !summary && newestHers) line(value) else field(value)
        val safe = raw.copy(
            title = field(raw.title),
            bigTitle = field(raw.bigTitle),
            text = words(raw.text),
            bigText = words(raw.bigText),
            subText = field(raw.subText),
            summaryText = words(raw.summaryText),
            textLines = raw.textLines.map { if (namesHer(it) || !summary && newestHers) line(it) else it },
            messages = raw.messages.map {
                if (it.sender?.let(isHer) == true) it.copy(text = it.text?.let(::mask), sender = hidden) else it
            },
            people = raw.people.map { if (isHer(it)) hidden else it },
            extras = raw.extras.mapValues { if (namesHer(it.value)) line(it.value) else it.value },
        )
        // Someone else's words may still name her.
        return safe.copy(
            title = safe.title?.let(::scrub),
            text = safe.text?.let(::scrub),
            bigText = safe.bigText?.let(::scrub),
            conversationTitle = safe.conversationTitle?.let(::scrub),
            textLines = safe.textLines.map(::scrub),
            messages = safe.messages.map { it.copy(text = it.text?.let(::scrub)) },
            extras = safe.extras.mapValues { scrub(it.value) },
        )
    }

    private companion object {
        const val HIDDEN = "Private"
        val longNumber = Regex("\\d{9,}")
    }
}
