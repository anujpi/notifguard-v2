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

    /** No more than [limit] characters, without half of one at the end, and no control characters but new lines and tabs. */
    fun clip(value: CharSequence, limit: Int): String {
        var end = minOf(value.length, limit)
        if (end in 1 until value.length && value[end - 1].isHighSurrogate()) end--
        return value.subSequence(0, end).toString().filter { !it.isISOControl() || it == '\n' || it == '\t' }
    }

    /** A name fit to show: no marks, counters or "~", original case kept. */
    fun display(value: String?): String =
        value.orEmpty().take(TEXT).replace(marks, "").replace(counter, "").replace(spaces, " ")
            .trim().removePrefix("~").trim()

    /** Form used to compare two names. */
    fun key(value: String?): String {
        val normal = Normalizer.normalize(value.orEmpty().take(TEXT), Normalizer.Form.NFKC).replace(invisible, "")
        return display(normal).uppercase(Locale.ROOT).lowercase(Locale.ROOT)
    }

    /** Last 10 digits when [value] is entirely a phone number of 7 digits or more, else null. */
    fun phone(value: String?): String? {
        val text = display(Normalizer.normalize(value.orEmpty().take(TEXT), Normalizer.Form.NFKC).replace(invisible, ""))
            .removePrefix("tel:").replace("%20", " ").replace("%2B", "+").trim()
        if (!phoneShape.matches(text)) return null
        return text.filter(Char::isDigit).takeIf { it.length >= 7 }?.takeLast(10)
    }

    /** The number inside a WhatsApp personal chat id. Group and hidden-number ids have none. */
    fun jidPhone(value: String?): String? =
        value?.takeIf { it.endsWith("@s.whatsapp.net") }
            ?.substringBefore('@')?.substringBefore(':')?.let(::phone)
}
