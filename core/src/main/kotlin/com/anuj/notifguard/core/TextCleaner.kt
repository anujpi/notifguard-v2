package com.anuj.notifguard.core

import java.text.Normalizer
import java.util.Locale

/** Turns the decorated names apps put in notifications into something comparable. */
object TextCleaner {
    /** No name, and no message, is longer than these. Apps can send any amount, and reading it all would freeze the phone. */
    const val NAME = 500
    const val TEXT = 5_000

    /** Bidi marks and zero-width characters. Zero-width joiners stay, emoji need them. */
    private val marks = Regex("[\\u200B\\u200E\\u200F\\u202A-\\u202E\\u2060-\\u2064\\u2066-\\u2069\\uFEFF]")
    private val invisible = Regex("[\\p{Cf}\\uFE00-\\uFE0F\\x{E0100}-\\x{E01EF}]")
    private val counter =
        Regex("(?<!\\s)\\s*\\(\\s*\\d+\\s*(?:new\\s+)?(?:messages?|msgs?)\\s*\\)(?=\\s*(?::|$))", RegexOption.IGNORE_CASE)
    private val spaces = Regex("[\\s\\p{Z}]+")
    private val phoneShape = Regex("\\+?[0-9 ().\\-\\u2010-\\u2015]+")

    /** No more than [limit] characters, without half of one at the end, no control characters but new lines and tabs, and no piles of accents. */
    fun clip(value: CharSequence, limit: Int): String {
        var end = minOf(value.length, limit)
        if (end in 1 until value.length && value[end - 1].isHighSurrogate()) end--
        return unpiled(value.subSequence(0, end).toString().filter { !it.isISOControl() || it == '\n' || it == '\t' })
    }

    /** Full-width and other odd letters as plain ones. One sign can stand for a whole sentence, so a long text grows no longer. */
    fun even(value: String): String =
        if (value.all { it.code < 128 }) value else Normalizer.normalize(unpiled(value), Normalizer.Form.NFKC).take(maxOf(value.length, NAME))

    /** No script piles many marks on one letter, and a search for whole words goes back over all of them each time. */
    private fun unpiled(value: String): String {
        var marks = 0
        return value.filter { c ->
            marks = if (c.code >= 128 && c.category in piled) marks + 1 else 0
            marks <= PILE
        }
    }

    private val piled = setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK)
    private const val PILE = 8

    /** A name fit to show: no marks, counters or "~", original case kept. */
    fun display(value: String?): String =
        value.orEmpty().take(TEXT).replace(marks, "").replace(counter, "").replace(spaces, " ")
            .trim().removePrefix("~").trim()

    /** Form used to compare two names. */
    fun key(value: String?): String {
        val normal = even(value.orEmpty().take(TEXT)).replace(invisible, "")
        return display(normal).uppercase(Locale.ROOT).lowercase(Locale.ROOT)
    }

    /** Last 10 digits when [value] is entirely a phone number of 7 digits or more, else null. */
    fun phone(value: String?): String? {
        val text = display(even(value.orEmpty().take(TEXT)).replace(invisible, ""))
            .removePrefix("tel:").replace("%20", " ").replace("%2B", "+").trim()
        if (!phoneShape.matches(text)) return null
        return text.filter(Char::isDigit).takeIf { it.length >= 7 }?.takeLast(10)
    }

    /** The number inside a WhatsApp personal chat id. Group and hidden-number ids have none. */
    fun jidPhone(value: String?): String? =
        value?.takeIf { it.endsWith("@s.whatsapp.net") }
            ?.substringBefore('@')?.substringBefore(':')?.let(::phone)
}
