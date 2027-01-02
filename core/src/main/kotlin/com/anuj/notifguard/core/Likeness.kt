package com.anuj.notifguard.core

import java.text.Normalizer

/** Whether a chat's name looks like a picked person's: a new number usually keeps part of it. Only ever asked, never acted on. */
object Likeness {
    private val accents = Regex("[\\u0300-\\u036F]")
    private val possessive = Regex("['’]s\\b")
    private val apostrophes = Regex("['’]")
    private val gaps = Regex("[^\\p{L}\\p{M}\\p{N}]+")

    /** Words many chats have, which say nothing about who it is. */
    private val generic = setOf(
        "bhai", "bhaiya", "bro", "didi", "di", "sir", "maam", "mam", "madam", "ji", "sis", "dear", "uncle", "aunty",
        "college", "school", "class", "hostel", "office", "work", "group", "gang", "team", "family", "friends", "official",
        "section", "batch", "year", "wala", "new", "old", "number", "the", "and", "of", "my", "me",
        "भाई", "भैया", "जी", "सर", "दीदी",
    )

    fun words(name: String): Set<String> =
        Normalizer.normalize(TextCleaner.key(name), Normalizer.Form.NFD)
            .replace(accents, "")
            .replace(possessive, "")
            .replace(apostrophes, "")
            .split(gaps)
            .filter { word -> word.length > 1 && word !in generic && !word.all(Char::isDigit) }
            .toSet()

    /** The picked people a chat called [name] resembles: groups only with groups, and never anybody private. */
    fun of(name: String, isGroup: Boolean, contacts: List<Contact>): List<Contact> {
        val words = words(name)
        return contacts.filter { c ->
            c.tier == Tier.PICKED && (c.kind == ContactKind.GROUP) == isGroup && words(c.name).any { it in words }
        }
    }
}

/** The same contact, known by a chat's [chat] handles as well. */
fun Contact.linking(chat: List<Handle>): Contact = copy(handles = (handles + chat).distinct())
