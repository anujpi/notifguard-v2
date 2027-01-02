package com.anuj.notifguard.core

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

/** How often he opened and answered one chat on one day. */
@Serializable
data class HabitDay(val day: Long, val opens: Int = 0, val answers: Int = 0)

/** Who to suggest picking, going by the chats he opens and answers. */
object Habit {
    const val KEEP_DAYS = 30
    const val WINDOW_DAYS = 14
    const val MIN_TIMES = 4
    const val MIN_DAYS = 3
    const val ANSWER_WEIGHT = 2
    /** How long "Not now" hides a chat. */
    const val HIDDEN_DAYS = 30
    /** "Not now" this many times hides it for good. */
    const val FOR_GOOD = 2
    const val CHATS = 200
    const val DAY_MILLIS = 24 * 60 * 60_000L

    fun day(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()

    /** [days] with one more on [today], and without what is too old to keep. */
    fun noted(days: List<HabitDay>, today: Long, answered: Boolean): List<HabitDay> {
        val kept = days.filter { it.day > today - KEEP_DAYS }
        val before = kept.firstOrNull { it.day == today } ?: HabitDay(today)
        val next = if (answered) before.copy(answers = before.answers + 1) else before.copy(opens = before.opens + 1)
        return kept.filter { it.day != today } + next
    }

    private fun window(days: List<HabitDay>, today: Long) = days.filter { it.day > today - WINDOW_DAYS && it.day <= today }

    /** Opens and answers lately, an answer counting for more. */
    fun times(days: List<HabitDay>, today: Long): Int = window(days, today).sumOf { it.opens + ANSWER_WEIGHT * it.answers }

    fun due(days: List<HabitDay>, hiddenUntil: Long, notNows: Int, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (notNows >= FOR_GOOD || now < hiddenUntil) return false
        val today = day(now, zone)
        return window(days, today).size >= MIN_DAYS && times(days, today) >= MIN_TIMES
    }
}

/** Whether a chat is a private person's, or shows or hints at one: by its name or by what it is known by. */
fun privateIn(packageName: String, name: String, isGroup: Boolean, handles: List<Handle>, contacts: List<Contact>): Boolean {
    val private = contacts.filter { it.tier == Tier.PRIVATE }.map { it.copy(enabled = true) }
    if (private.any { contact -> handles.any { it in contact.handles } }) return true
    val shown = RawNotification(
        key = "", packageName = packageName, title = name, conversationTitle = name.takeIf { isGroup },
        textLines = handles.map { it.value },
    )
    return touchesPrivate(shown, private)
}
