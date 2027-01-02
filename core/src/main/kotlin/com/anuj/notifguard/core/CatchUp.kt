package com.anuj.notifguard.core

import java.time.ZoneId

/**
 * One message that waited, as it may be shown: nothing of anybody private gets this far.
 * @param chat tells one chat from another. [who] wrote it, in a group; null in a chat with just them.
 * @param quotable false where the words may not be repeated, though the message still counts.
 */
data class Held(val chat: String, val title: String, val who: String?, val text: String, val time: Long, val quotable: Boolean = true)

/** One chat's line in the catch-up. */
data class CaughtChat(val chat: String, val title: String, val count: Int, val snippet: String?, val newest: Long)

/** Whether a text says the name or number of somebody private. Made once for a list, as each name is a pattern to compile. */
class PrivateNames(contacts: List<Contact>) {
    private val private = contacts.filter { it.tier == Tier.PRIVATE }
    private val byApp = HashMap<String, List<PrivateMentions>>()

    fun says(text: String, packageName: String): Boolean =
        private.isNotEmpty() && byApp.getOrPut(packageName) { private.map { PrivateMentions(it, packageName) } }.any { it.inText(text) }
}

/** What is most worth looking at, told by plain rules: asked for, asked something, a date, several tries. */
object CatchUp {
    private const val ASKED_FOR = 6
    private const val QUESTION = 4
    private const val DATE = 3
    private const val TRIES = 3
    private const val TRIES_WITHIN = 10 * 60_000L
    private const val SNIPPET = 64
    private const val LEAD = 24

    private fun words(pattern: String) = Regex("(?<![\\p{L}\\p{M}\\p{N}])(?:$pattern)(?![\\p{L}\\p{M}\\p{N}])", RegexOption.IGNORE_CASE)

    private val askedFor = words(
        "urgent(?:ly)?|asap|emergency|important|call (?:me|back|now|karo?|kr)|ring me|pick ?up|phone (?:utha|uthao)|" +
            "where (?:are|r) (?:you|u)|where r u|reply (?:me|fast|pls|plz|please|karo?)|(?:pls|plz|please) (?:reply|call)|" +
            "kaha+n?|kahan|kidhar|kab|jaldi|bhai sun|sun (?:na|bhai|yaar)|suno",
    )

    /**
     * "Who" and "when" open a question only at the start of a sentence: "the one who called" asks nothing. "Do" and
     * "have" only with somebody after them: "have a good day" asks nothing either.
     */
    private val question = Regex(
        "(?:^|[.!\\n,] *)(?:(?:who|what|when|where|why|how|which|any(?:one|body))(?=[ '’])|" +
            "(?:can|could|will|would|are|is|am|do|does|did|have|has|shall|should) +(?:you|u|we|i|he|she|they|it|this|that|there|anyone)(?![\\p{L}]))|" +
            "(?<![\\p{L}\\p{M}])(?:kya|kyu+n?|kaise|kaun|kitn[aei])(?![\\p{L}\\p{M}])|[?？]",
        RegexOption.IGNORE_CASE,
    )

    /** Shops ask questions and call things urgent too. */
    private val sales = words("offers?|sale|discount|cashback|coupon|promo|otp|unsubscribe|\\d+ ?% ?off|flat \\d+")
    private val links = Regex("(?:https?://|www\\.)\\S+", RegexOption.IGNORE_CASE)
    private val gaps = Regex("\\s+")

    private class Told(val message: Held, val score: Int, val at: Int)

    private fun told(message: Held, zone: ZoneId): Told {
        // An address holds question marks of its own. Blanked to the same length, so places in the text still hold.
        val said = links.replace(message.text) { " ".repeat(it.value.length) }
        if (!message.quotable || sales.containsMatchIn(said)) return Told(message, 0, 0)
        val asked = askedFor.find(said)
        val query = question.find(said)
        val dated = Dates.read(said, message.time, zone)?.let { it.date != null || it.change != null } == true
        val score = (if (asked != null) ASKED_FOR else 0) + (if (query != null) QUESTION else 0) + (if (dated) DATE else 0)
        return Told(message, score, asked?.range?.first ?: query?.range?.first ?: 0)
    }

    /** Three or more from one of them inside ten minutes. In a group that is only talk. */
    private fun keptTrying(messages: List<Held>): Boolean {
        if (messages.any { it.who != null }) return false
        val times = messages.map { it.time }.sorted()
        return times.windowed(3).any { it.last() - it.first() <= TRIES_WITHIN }
    }

    /**
     * One line a chat, most worth looking at first, then most messages, then newest. A chat counts its best message
     * only, and a group's for half, so that no amount of chatter gets above a question put to him.
     */
    fun chats(held: List<Held>, zone: ZoneId = ZoneId.systemDefault()): List<CaughtChat> =
        held.groupBy { it.chat }.map { (chat, messages) ->
            val best = messages.map { told(it, zone) }.filter { it.message.quotable }
                .maxWithOrNull(compareBy<Told> { it.score }.thenBy { it.message.time })
            val group = messages.any { it.who != null }
            val score = (best?.score ?: 0) * (if (group) 1 else 2) + (if (keptTrying(messages)) TRIES * 2 else 0)
            val line = CaughtChat(chat, messages.first().title, messages.size, best?.let(::snippet), messages.maxOf { it.time })
            score to line
        }.sortedWith(
            compareByDescending<Pair<Int, CaughtChat>> { it.first }.thenByDescending { it.second.count }.thenByDescending { it.second.newest },
        ).map { it.second }

    /** One line of it, cut between words, and from further in where what tells is late. */
    private fun snippet(told: Told): String {
        val text = told.message.text
        var from = 0
        if (told.at > SNIPPET - LEAD) {
            val space = text.lastIndexOfAny(charArrayOf(' ', '\n'), told.at - LEAD)
            if (space > 0) from = space + 1
        }
        val line = text.substring(from).replace(gaps, " ").trim()
        var cut = line
        if (line.length > SNIPPET) {
            val space = line.lastIndexOf(' ', SNIPPET)
            var end = if (space > SNIPPET / 2) space else SNIPPET
            if (line[end - 1].isHighSurrogate()) end--
            cut = line.substring(0, end).trimEnd(',', '.', ';', ':') + "…"
        }
        val words = if (from > 0) "…$cut" else cut
        return told.message.who?.let { "$it: $words" } ?: words
    }
}
