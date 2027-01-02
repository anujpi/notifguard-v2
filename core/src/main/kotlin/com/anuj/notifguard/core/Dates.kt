package com.anuj.notifguard.core

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** [at] is the last minute of the day where only the day is known. */
data class DueDate(val at: Long, val allDay: Boolean)

enum class DateChange { CANCELLED, POSTPONED }

/** [topic] tells one kind of thing from another, so that "test cancelled" finds the test and not the fees. */
data class Reading(val topic: String, val change: DateChange?, val date: DueDate?)

/**
 * Exam dates and deadlines said in a message. Day before month, and counted from when the message was sent.
 * Missing one is better than making one up: a date counts only next to a word that says what it is for.
 */
object Dates {
    private const val NEAR = 60
    private const val HALF_YEAR = 183L
    /** How far before and after a date its telling words are looked for. */
    private const val BESIDE = 48

    private fun words(pattern: String) = Regex("(?<![\\p{L}\\p{N}])(?:$pattern)(?![\\p{L}\\p{N}])")

    private val topics = listOf(
        "exam" to words("exams?|mid[ -]?sems?|end[ -]?sems?"),
        "test" to words("tests?(?![ -]+(?:match|drive|series|cricket))"),
        "quiz" to words("quiz(?:zes)?"),
        "viva" to words("vivas?"),
        "practical" to words("practicals"),
        "presentation" to words("presentations?"),
        "fees" to words("fees?"),
        "work" to words("deadlines?|submit|submission|assignments?|due(?! +to\\b)|last +(?:date|day)"),
        "class" to words("class(?:es)?|lectures?"),
    )

    /** Shops and codes talk of last days and tests too. */
    private val noise = words("otp|one[ -]time|offers?|sale|discount|cashback|coupon|recharge|promo|\\d+ ?% ?off|flat \\d+")

    private val cancelled = words("cancel(?:l?ed)?")
    private val moved = words("postponed?|preponed?|rescheduled?|shifted|extended|pushed|moved to")
    private val none = words("no +(?:class|classes|lecture|test|exam|quiz|viva|lab)")
    private val notChanged = words("(?:not|never) +(?:cancel(?:l?ed)?|postponed)")

    private val past = words("yesterday|ago|last +(?:week|month|year|night|monday|tuesday|wednesday|thursday|friday|saturday|sunday)|tha|thi")
    private val over = words("was|were|hua|hui|gaya|gayi|diya|kiya|went|happened|submitted|done")

    private val futureHint = words("tak|hai|h|hain|hoga|hogi|honge|hona|karna|karni|krna|krni|kar|karo|kardo|dena|deni|submit|jama|ana|aana|lana|will|by|before|se|ko|milega|lagega")

    private const val MONTH = "jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?"
    private val slashed = Regex("(?<![\\d/.\\-:₹])(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}|\\d{2}))?(?![\\d/]|\\.\\d)")
    private val dotted = Regex("(?<![\\d/.\\-])(\\d{1,2})([.\\-])(\\d{1,2})\\2(20\\d\\d|\\d\\d)(?![\\d/]|[.\\-]\\d)")
    private val dayMonth = words("(\\d{1,2})(?:st|nd|rd|th)?[ -]+(?:of +)?($MONTH)(?:[ ,\\-]+(20\\d\\d))?")
    private val monthDay = words("($MONTH)\\.? +(\\d{1,2})(st|nd|rd|th)?(?![:/]\\d)(?:[ ,]+(20\\d\\d))?")
    private val ordinal = words("(\\d{1,2})(?:st|nd|rd|th)")
    private val weekday = words("(?:(next|this) +)?(monday|tuesday|wednesday|thursday|friday|saturday|sunday|mon|tues?|wed|thur?s?|fri|sat|sun)")
    private val relative = words("day +after +(?:tomorrow|tmrw)|today|tonight|aaj|tomorrow|tomm?orr?r?ow|tmrw|tmr|tmw|kal|parso|parson")

    private val beforeDate = Regex("(?:(?<![a-z])(?:on|by|before|till|until|from|to|date|is|exam|test|quiz|viva|deadline|due)) *[:\\-]? *(?:the )?$")
    private val notADate = Regex("(?:(?<![a-z])(?:chapters?|ch|units?|page|pg|room|questions?|ques|q|modules?|sem|part|sec|section|batch|roll|no|lab|got|scored?|marks?|of|only|group|exercise|ex|set|paper|lecture|rs|inr)\\.?|₹) *[:\\-]? *$")
    private val countedAfter = Regex("^ *(?:marks?|correct|score|runs|overs|%)")
    private val rankAfter = Regex("^ *(?:class|std|standard|board|grade|fail|pass|sem|semester|floor|chapter|question|marks|rank|year|unit|position|batch|lecture|period|edition|time)(?![a-z])")

    private val clockTime = words("(\\d{1,2})(?:[:.]([0-5]\\d))? ?(am|pm)")
    private val colonTime = Regex("(?<![\\d:.])([01]?\\d|2[0-3]):([0-5]\\d)(?![\\d:])")
    private val bareTime = Regex("(?<![a-z])(?:at|by) +(\\d{1,2})(?=\\s*(?:$|[,)]|o'?clock))")
    private val baje = words("(\\d{1,2})(?::([0-5]\\d))? *baje")
    private val sentenceEnd = Regex("[!?\\n;]+|\\.(?=\\s|$)")

    /** The year 9000. */
    private const val LATEST = 221_845_392_000_000L

    /** Null when nothing here is about an exam, a deadline or a class. */
    fun read(text: String, sent: Long, zone: ZoneId = ZoneId.systemDefault()): Reading? {
        // An app may write any time, and no calendar goes that far.
        if (sent !in 0..LATEST) return null
        val spelled = text.take(TextCleaner.TEXT).replace(Regex("(?i)\\b([ap])\\.m\\.?"), "$1m")
        val lower = spelled.lowercase().let { if (it.length == spelled.length) it else spelled }
        if (noise.containsMatchIn(lower)) return null
        val now = Instant.ofEpochMilli(sent).atZone(zone)
        var bare: Reading? = null
        var from = 0
        val ends = sentenceEnd.findAll(lower).map { it.range to it.value }.toList() + ((lower.length until lower.length) to "")
        for ((range, end) in ends) {
            val start = from
            from = range.last + 1
            if (range.first < start) continue
            val sentence = lower.substring(start, range.first)
            if ('?' in end) continue
            val found = topics.mapNotNull { (topic, regex) -> regex.find(sentence)?.let { topic to regex } }
            if (found.isEmpty()) continue
            val change = change(sentence)
            // A class matters only when something happens to it.
            val topic = found.firstOrNull { it.first != "class" }?.first ?: "class".takeIf { change != null } ?: continue
            val cues = found.flatMap { (_, regex) -> regex.findAll(sentence).map { it.range }.toList() }
            val gone = past.containsMatchIn(sentence) || change == null && over.containsMatchIn(sentence)
            val date = if (gone) null else date(sentence, spelled.substring(start, range.first), cues, change, now.toLocalDate())
            val due = if (gone) null else due(sentence, date, change, sent, now.toLocalDate(), zone)
            if (due != null) return Reading(topic, change, due)
            if (change != null && bare == null) bare = Reading(topic, change, null)
        }
        return bare
    }

    /** Whether [text] says the name or number of somebody private, so that no date is taken from it. */
    fun namesPrivate(text: String, packageName: String, contacts: List<Contact>): Boolean =
        contacts.any { it.tier == Tier.PRIVATE && PrivateMentions(it, packageName).inText(text) }

    private fun change(sentence: String): DateChange? = when {
        notChanged.containsMatchIn(sentence) -> null
        moved.containsMatchIn(sentence) -> DateChange.POSTPONED
        cancelled.containsMatchIn(sentence) || none.containsMatchIn(sentence) -> DateChange.CANCELLED
        else -> null
    }

    private class Found(val range: IntRange, val date: LocalDate)

    private fun date(sentence: String, spelled: String, cues: List<IntRange>, change: DateChange?, today: LocalDate): LocalDate? {
        val all = mutableListOf<Found>()
        /** The first to claim a piece of text keeps it: "12th March" is not also "12th". */
        fun add(range: IntRange, date: LocalDate?) {
            if (all.none { it.range.first <= range.last && range.first <= it.range.last }) {
                all += Found(range, date ?: LocalDate.MIN)
            }
        }
        fun upTo(end: Int) = sentence.substring((end - BESIDE).coerceAtLeast(0), end)
        fun before(m: MatchResult) = upTo(m.range.first)
        fun after(m: MatchResult) = sentence.substring(m.range.last + 1, (m.range.last + 1 + BESIDE).coerceAtMost(sentence.length))

        dotted.findAll(sentence).forEach { add(it.range, calendar(it.num(1), it.num(3), it.num(4), today)) }
        slashed.findAll(sentence).forEach { m ->
            val day = m.num(1)
            val month = m.num(2)
            val year = m.groupValues[3].toIntOrNull()
            val counted = year == null && (
                notADate.containsMatchIn(before(m)) || countedAfter.containsMatchIn(after(m)) || m.value == "24/7" ||
                    day <= month && (month == 5 || month == 10) && !beforeDate.containsMatchIn(before(m))
                )
            if (!counted) add(m.range, calendar(day, month, year, today))
        }
        dayMonth.findAll(sentence).forEach { add(it.range, calendar(it.num(1), month(it.groupValues[2]), it.groupValues[3].toIntOrNull(), today)) }
        monthDay.findAll(sentence).forEach { m ->
            // "you may 2..." is no date.
            val verb = m.groupValues[1] == "may" && m.groupValues[3].isEmpty() && spelled.getOrNull(m.range.first) != 'M'
            if (!verb) add(m.range, calendar(m.num(2), month(m.groupValues[1]), m.groupValues[4].toIntOrNull(), today))
        }
        ordinal.findAll(sentence).forEach { m ->
            val said = beforeDate.containsMatchIn(before(m)) || Regex("^ *(?:ko|tak|tareekh|tarikh)(?![a-z])").containsMatchIn(after(m))
            if (said && !rankAfter.containsMatchIn(after(m))) add(m.range, dayOfMonth(m.num(1), today))
        }
        weekday.findAll(sentence).forEach { m ->
            val name = m.groupValues[2]
            val prefix = before(m)
            if (Regex("(?<![a-z])(?:last|every|each) +$").containsMatchIn(prefix)) return@forEach
            if (!name.endsWith("day") && m.groupValues[1].isEmpty() && !beforeDate.containsMatchIn(prefix)) return@forEach
            val day = DayOfWeek.entries.first { it.name.lowercase().startsWith(name.take(3)) }
            // Said on that very day it could mean today or a week on, so it says neither.
            add(m.range, if (day == today.dayOfWeek && m.groupValues[1] != "next") null else today.with(TemporalAdjusters.next(day)))
        }
        relative.findAll(sentence).forEach { m ->
            val word = m.value
            val days = when {
                word.startsWith("day") || word.startsWith("parso") -> 2L
                word == "today" || word == "tonight" || word == "aaj" -> 0L
                else -> 1L
            }
            // Kal is yesterday too, and parso the day before it.
            val either = word == "kal" || word.startsWith("parso")
            if (!either || change != null || futureHint.containsMatchIn(sentence)) add(m.range, today.plusDays(days))
        }

        fun distance(found: Found) = cues.minOf { maxOf(it.first - found.range.last, found.range.first - it.last, 0) }
        val near = all.filter { it.date != LocalDate.MIN && distance(it) <= NEAR }
        // "Postponed from the 12th to the 20th" means the 20th.
        val newer = if (change == DateChange.POSTPONED) near.lastOrNull { Regex("(?<![a-z])(?:to|till|until) +(?:the )?$").containsMatchIn(upTo(it.range.first)) } else null
        return (newer ?: near.minByOrNull(::distance))?.date
    }

    private fun due(sentence: String, date: LocalDate?, change: DateChange?, sent: Long, today: LocalDate, zone: ZoneId): DueDate? {
        fun at(day: LocalDate, time: LocalTime) = day.atTime(time).atZone(zone).toInstant().toEpochMilli()
        val time = time(sentence)
        if (date == null) {
            // "Submit by 5 pm" is today; a bare "at 5" could be any day.
            if (time == null || !time.second || change != null || !Regex("(?<![a-z])(?:by|before|at|till) ").containsMatchIn(sentence)) return null
            return at(today, time.first).takeIf { it > sent }?.let { DueDate(it, allDay = false) }
        }
        if (time == null) return DueDate(at(date, LocalTime.of(23, 59)), allDay = true)
        return at(date, time.first).takeIf { it > sent }?.let { DueDate(it, allDay = false) }
    }

    /** The first time said, and whether it was written as a clock shows it. */
    private fun time(sentence: String): Pair<LocalTime, Boolean>? {
        if (words("midnight").containsMatchIn(sentence)) return LocalTime.of(23, 59) to true
        clockTime.findAll(sentence).forEach { m ->
            val hour = m.num(1)
            if (hour in 1..12) return LocalTime.of(hour % 12 + if (m.groupValues[3] == "pm") 12 else 0, m.groupValues[2].toIntOrNull() ?: 0) to true
        }
        colonTime.find(sentence)?.let { return LocalTime.of(guess(it.num(1), sentence), it.num(2)) to true }
        val said = baje.find(sentence) ?: bareTime.find(sentence) ?: return null
        val hour = said.num(1)
        if (hour !in 1..12) return null
        return LocalTime.of(guess(hour, sentence), said.groupValues.getOrNull(2)?.toIntOrNull() ?: 0) to false
    }

    /** College hours, where neither am nor pm is said. */
    private fun guess(hour: Int, sentence: String): Int = when {
        hour !in 1..11 -> hour
        words("shaam|sham|raat|evening|night").containsMatchIn(sentence) -> hour + 12
        words("subah|morning").containsMatchIn(sentence) -> hour
        hour <= 7 -> hour + 12
        else -> hour
    }

    private fun MatchResult.num(group: Int) = groupValues[group].toInt()

    private fun month(name: String) = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec").indexOf(name.take(3)) + 1

    private fun day(year: Int, month: Int, day: Int): LocalDate? = try {
        LocalDate.of(year, month, day)
    } catch (e: DateTimeException) {
        null
    }

    /** Without a year it is the next one to come, if that is within half a year: further off it is more likely past. */
    private fun calendar(day: Int, month: Int, year: Int?, today: LocalDate): LocalDate? {
        if (year != null) {
            val full = day(if (year < 100) 2000 + year else year, month, day) ?: return null
            return full.takeIf { ChronoUnit.DAYS.between(today, it) in 0..366 }
        }
        val next = day(today.year, month, day)?.takeIf { !it.isBefore(today) } ?: day(today.year + 1, month, day) ?: return null
        return next.takeIf { ChronoUnit.DAYS.between(today, it) <= HALF_YEAR }
    }

    /** "The 2nd", said late in a month, is next month's. */
    private fun dayOfMonth(day: Int, today: LocalDate): LocalDate? {
        day(today.year, today.monthValue, day)?.takeIf { !it.isBefore(today) }?.let { return it }
        val after = today.plusMonths(1)
        return day(after.year, after.monthValue, day)?.takeIf { ChronoUnit.DAYS.between(today, it) <= 21 }
    }
}
