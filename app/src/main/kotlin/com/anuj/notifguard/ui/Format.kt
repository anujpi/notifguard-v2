package com.anuj.notifguard.ui

import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.TextCleaner
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.DebugEntry
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.core.RawJson
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private fun at(time: Long) = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())

fun clock(time: Long): String = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH).format(at(time)).lowercase()

fun dayOf(time: Long): LocalDate = at(time).toLocalDate()

fun dayLabel(day: LocalDate, today: LocalDate = LocalDate.now()): String {
    val pattern = when (ChronoUnit.DAYS.between(day, today)) {
        0L -> return "Today"
        1L -> return "Yesterday"
        in 2L..6L -> "EEEE"
        else -> "d MMMM"
    }
    return DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH).format(day)
}

/** Time today, otherwise the day. */
fun stamp(time: Long): String = dayOf(time).let { if (it == LocalDate.now()) clock(time) else dayLabel(it) }

/** The next 7 in the morning that is at least an hour away. */
fun morning(now: Long): Long {
    val seven = at(now).truncatedTo(ChronoUnit.DAYS).withHour(7).toInstant().toEpochMilli()
    return if (seven - now >= 3_600_000) seven else at(now).plusDays(1).truncatedTo(ChronoUnit.DAYS).withHour(7).toInstant().toEpochMilli()
}

/** As one line: who said it, where that isn't plain. */
val StoredMessage.line: String
    get() = if (mine) "You: $text" else if (groupName != null) "$senderName: $text" else text

/** What a plug shows without a symbol: the first letter, or the last two digits of a number, since they all start alike. */
val Contact.initial: String
    get() = mark(name)

fun mark(name: String): String {
    val first = name.trim().ifEmpty { return "" }.codePointAt(0)
    val digits = name.filter(Char::isDigit)
    if (!Character.isLetter(first) && digits.length >= 2) return digits.takeLast(2)
    return String(Character.toChars(first)).uppercase()
}

/** Words that would give a private contact away. */
private fun secrets(contacts: List<Contact>): List<String> = contacts.filter { it.tier == Tier.PRIVATE }.flatMap { c ->
    listOf(c.name) + c.handles.filter { it.type in setOf(HandleType.NAME, HandleType.USERNAME, HandleType.PHONE) }.map { it.value }
}.map { it.trim() }.filter { it.isNotEmpty() }

/** Messages safe to show outside the vault: nothing filed under a private contact, and their name blanked. */
fun discreet(messages: List<StoredMessage>, contacts: List<Contact>): List<StoredMessage> {
    val hidden = contacts.filter { it.tier == Tier.PRIVATE }.map { it.id }.toSet()
    // Matched as storage matches them, so that a number written another way is still theirs.
    val words = secrets(contacts)
    val keys = words.map { TextCleaner.key(it.removePrefix("@")) }.filter { it.isNotEmpty() }.toSet()
    val phones = words.mapNotNull(TextCleaner::phone).toSet()
    val asked = HashMap<String, Boolean>()
    fun named(value: String) = keys.isNotEmpty() && asked.getOrPut(value) {
        TextCleaner.key(value) in keys || TextCleaner.phone(value)?.let { it in phones } == true
    }
    return messages
        .filter { it.contactId == null || it.contactId !in hidden }
        .filterNot { it.groupName == null && named(it.senderName) }
        .map { if (named(it.senderName)) it.copy(senderName = "Someone") else it }
}

fun discreetLog(entries: List<DebugEntry>, contacts: List<Contact>): List<DebugEntry> {
    val words = secrets(contacts)
    if (words.isEmpty()) return entries
    return entries.filter { entry ->
        val json = RawJson.encode(entry.raw)
        words.none { json.contains(it, ignoreCase = true) }
    }
}
