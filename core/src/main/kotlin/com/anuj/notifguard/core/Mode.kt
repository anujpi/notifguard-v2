package com.anuj.notifguard.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.Serializable

/**
 * A mode lets only the people he names for it through: everybody else he picked rests until it ends, just as if he
 * had switched them off until then. It never touches anybody private. Which one is on is worked out from the clock
 * whenever it is asked, so nothing has to wake up to start or end it.
 */
@Serializable
enum class ModeId(val label: String) { LECTURE("Lecture"), EXAM("Exam"), SLEEP("Sleep") }

/** One time of the week. [days] are the days it starts on, 1 for Monday. [from] and [to] are minutes into a day. */
@Serializable
data class Slot(val days: Set<Int>, val from: Int, val to: Int)

@Serializable
data class ModeRules(
    /** One-time codes and someone trying again still get through, where they do at other times. */
    val othersPass: Boolean = true,
    val slots: List<Slot> = emptyList(),
    /** How long he last started it for, unless he gave [until], a minute of the day. */
    val minutes: Int = 60,
    val until: Int? = null,
) {
    companion object {
        fun of(mode: ModeId) = when (mode) {
            ModeId.LECTURE -> ModeRules()
            ModeId.EXAM -> ModeRules(othersPass = false, minutes = 180)
            ModeId.SLEEP -> ModeRules(until = 7 * 60)
        }
    }
}

/** One he started by hand. */
@Serializable
data class ModeRun(val mode: ModeId, val from: Long, val until: Long)

/** The one that is on. */
data class ModeNow(val mode: ModeId, val from: Long, val until: Long)

private const val DAY = 24 * 60 * 60_000L

fun GuardSettings.rules(mode: ModeId): ModeRules = modes[mode] ?: ModeRules.of(mode)

fun GuardSettings.withRules(mode: ModeId, rules: ModeRules): GuardSettings = copy(modes = modes + (mode to rules))

/** A hand-started one wins over the timetable, and of two times of the week the one that began later. */
fun GuardSettings.modeAt(now: Long, zone: ZoneId = ZoneId.systemDefault()): ModeNow? {
    // None is started for longer than a day, so more than that left means the clock was put back.
    modeRun?.takeIf { now < it.until && it.until - now <= DAY }?.let { return ModeNow(it.mode, it.from, it.until) }
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return ModeId.entries.flatMap { mode ->
        rules(mode).slots.flatMap { slot ->
            // The one that began yesterday, over midnight, or today's.
            listOf(today.minusDays(1), today).mapNotNull { slot.on(it, mode, zone) }
        }
    }.filter { run ->
        // Ended by hand: the rest of that time is skipped, the next one isn't.
        now >= run.from && now < run.until && modeEndedAt.let { it == null || it < run.from || it >= run.until }
    }.maxByOrNull { it.from }
}

private fun Slot.on(day: LocalDate, mode: ModeId, zone: ZoneId): ModeNow? {
    if (day.dayOfWeek.value !in days || from == to) return null
    val end = if (to > from) day else day.plusDays(1)
    return ModeNow(mode, millis(day, from, zone), millis(end, to, zone))
}

private fun millis(day: LocalDate, minute: Int, zone: ZoneId) =
    day.atStartOfDay().plusMinutes(minute.toLong()).atZone(zone).toInstant().toEpochMilli()

/** The next time the clock shows [minute] of the day. */
fun nextAt(minute: Int, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return millis(today, minute, zone).takeIf { it > now } ?: millis(today.plusDays(1), minute, zone)
}

/** Starting one by hand switches the guard on: with it off a mode would hold nothing back. */
private fun GuardSettings.started(mode: ModeId, now: Long, until: Long, rules: ModeRules) =
    guard(true).withRules(mode, rules).copy(modeRun = ModeRun(mode, now, until), lastMode = mode)

fun GuardSettings.startFor(mode: ModeId, minutes: Int, now: Long): GuardSettings =
    started(mode, now, now + minutes * 60_000L, rules(mode).copy(minutes = minutes, until = null))

fun GuardSettings.startUntil(mode: ModeId, minute: Int, now: Long, zone: ZoneId = ZoneId.systemDefault()): GuardSettings =
    started(mode, now, nextAt(minute, now, zone), rules(mode).copy(until = minute))

/** The last one he used, for as long as he last gave it. */
fun GuardSettings.startUsual(now: Long, zone: ZoneId = ZoneId.systemDefault()): GuardSettings {
    val rules = rules(lastMode)
    return rules.until?.let { startUntil(lastMode, it, now, zone) } ?: startFor(lastMode, rules.minutes, now)
}

fun GuardSettings.endMode(now: Long, zone: ZoneId = ZoneId.systemDefault()): GuardSettings {
    val ran = modeAt(now, zone)?.let { ModeRun(it.mode, it.from, now) }
    return copy(modeRun = null, modeEndedAt = now, endedRun = ran ?: endedRun)
}

/** How long after a mode has ended it can still be caught up on. */
private const val CATCH_UP_FOR = 12 * 60 * 60_000L

/**
 * The one that ended last, if that was lately and none is on now: when it began and when it really ended. Worked out
 * from the clock like [modeAt], so nothing has to be awake when a mode ends.
 */
fun GuardSettings.modeEnded(now: Long, zone: ZoneId = ZoneId.systemDefault()): ModeNow? {
    if (modeAt(now, zone) != null) return null
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val byHand = listOfNotNull(modeRun, endedRun).map { ModeNow(it.mode, it.from, it.until) }
    val weekly = ModeId.entries.flatMap { mode ->
        rules(mode).slots.flatMap { slot ->
            // One that ended lately can have begun two days back.
            (0L..2L).mapNotNull { slot.on(today.minusDays(it), mode, zone) }
        }
    }.map { run ->
        val cut = modeEndedAt?.takeIf { it >= run.from && it < run.until }
        if (cut == null) run else run.copy(until = cut)
    }
    // One still to end, by a clock put back, hasn't ended.
    val over = (byHand + weekly).filter { it.from < it.until && it.until <= now && now - it.until <= CATCH_UP_FOR }
    val last = over.maxByOrNull { it.until } ?: return null
    return last.copy(from = over.filter { it.until == last.until }.minOf { it.from })
}

/** Everybody as they are to be treated at [now]. Only to decide by: none of it is saved. */
fun GuardSettings.inMode(contacts: List<Contact>, now: Long, zone: ZoneId = ZoneId.systemDefault()): Pair<List<Contact>, GuardSettings> {
    val on = modeAt(now, zone) ?: return contacts to this
    val rested = contacts.map {
        if (it.tier != Tier.PICKED || !it.enabled || on.mode in it.modes) it
        else it.switched(false, on.until).copy(resting = true)
    }
    val settings = if (rules(on.mode).othersPass) this else copy(codesThrough = false, urgentThrough = false)
    return rested to settings
}
