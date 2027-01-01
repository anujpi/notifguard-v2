package com.anuj.notifguard.ui

import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.TextCleaner
import com.anuj.notifguard.data.StoredMessage
import java.text.Normalizer
import java.util.Locale

/**
 * A message with its words cleaned once, to be asked many times. Hand it only what [discreet] let through.
 * @param contact whom it is filed under, [app] what its app is called.
 */
class Searchable(val message: StoredMessage, contact: Contact?, val app: String) {
    /** The group, or the person's name. */
    val title = if (contact?.kind == ContactKind.GROUP) contact.name else message.groupName ?: contact?.name ?: message.senderName
    val words = listOf(message.text, message.senderName, message.groupName, contact?.name, app).joinToString("\n") { TextCleaner.key(it) }
}

/** A find as its row shows it: [line] from somewhere before the first of [marks], which are the found words in it. */
class Found(val entry: Searchable, val line: String, val marks: List<IntRange>)

fun terms(query: String): List<String> = TextCleaner.key(query).split(' ').filter { it.isNotEmpty() }

/** Those holding every one of [terms] at the start of a word, in the order given. Nothing asked finds nothing. */
fun search(all: List<Searchable>, terms: List<String>): List<Searchable> =
    if (terms.isEmpty()) emptyList() else all.filter { entry -> terms.all { starts(entry.words, it, 0) >= 0 } }

/** Where [term] next starts a word in [text], or -1. A term that opens with a sign or an emoji can be anywhere. */
private fun starts(text: String, term: String, from: Int): Int {
    var at = text.indexOf(term, from)
    while (at > 0 && inWord(term.codePointAt(0)) && inWord(text.codePointBefore(at))) at = text.indexOf(term, at + 1)
    return at
}

/** Vowel signs belong to their word, or every Hindi syllable would start one. */
private fun inWord(c: Int) = Character.isLetterOrDigit(c) || isSign(c)

private fun isSign(c: Int) = Character.getType(c).toByte().let {
    it == Character.NON_SPACING_MARK || it == Character.COMBINING_SPACING_MARK || it == Character.ENCLOSING_MARK
}

private const val ZWJ = 0x200D
private val viramas = intArrayOf(0x094D, 0x09CD, 0x0A4D, 0x0ACD, 0x0B4D, 0x0BCD, 0x0C4D, 0x0CCD, 0x0D4D)

/** The end of what is drawn as one thing from [start]: a change of weight inside it would pull a conjunct or an emoji apart. */
private fun cluster(text: String, start: Int): Int {
    var end = start + Character.charCount(text.codePointAt(start))
    while (end < text.length) {
        val next = text.codePointAt(end)
        val before = text.codePointBefore(end)
        if (!isSign(next) && next != ZWJ && before != ZWJ && before !in viramas && next !in 0x1F3FB..0x1F3FF) break
        end += Character.charCount(next)
    }
    return end
}

/** Where [terms] start words in [line] as it is written, which cleaning would have moved. */
fun marks(line: String, terms: List<String>): List<IntRange> {
    val clean = StringBuilder()
    val from = ArrayList<Int>(line.length)
    val to = ArrayList<Int>(line.length)
    var at = 0
    while (at < line.length) {
        val end = cluster(line, at)
        val part = line.substring(at, end)
        val folded = if (part.length == 1 && part[0].code < 128) part.lowercase(Locale.ROOT) else Normalizer.normalize(part, Normalizer.Form.NFKC)
            .filterNot { Character.getType(it).toByte() == Character.FORMAT || it in '\uFE00'..'\uFE0F' }
            .uppercase(Locale.ROOT).lowercase(Locale.ROOT)
        for (c in folded) {
            clean.append(c)
            from += at
            to += end
        }
        at = end
    }
    val text = clean.toString()
    return terms.flatMap { term ->
        generateSequence(starts(text, term, 0).takeIf { it >= 0 }) { starts(text, term, it + 1).takeIf { next -> next >= 0 } }
            .map { from[it] until to[it + term.length - 1] }.toList()
    }.sortedBy { it.first }
}

/** A find this far into a message could fall below the three lines shown, at large text. */
private const val NEAR = 40
private const val LEAD = 24
private val gaps = Regex("\\s+")

/** [entry]'s message as one line, cut short before a late first find. Who said it stays in front. */
fun found(entry: Searchable, terms: List<String>): Found {
    val line = entry.message.line.replace(gaps, " ")
    val said = (line.length - entry.message.text.replace(gaps, " ").length).coerceAtLeast(0)
    val all = marks(line, terms)
    val first = all.firstOrNull { it.first >= said }?.first
    if (first == null || first - said <= NEAR) return Found(entry, line, all)
    var cut = line.indexOf(' ', first - LEAD).let { if (it in 0 until first) it + 1 else first - LEAD }
    if (line[cut].isLowSurrogate()) cut--
    val short = line.take(said) + "…" + line.substring(cut)
    return Found(entry, short, marks(short, terms))
}
