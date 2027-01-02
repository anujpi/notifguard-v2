package com.anuj.notifguard.core

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModeTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    /** 4 January 2027 is a Monday. */
    private fun at(day: Int, hour: Int, minute: Int = 0, where: ZoneId = zone) =
        LocalDateTime.of(2027, 1, 3 + day, hour, minute).atZone(where).toInstant().toEpochMilli()

    private fun slot(from: Int, to: Int, vararg days: Int) = Slot(days.toSet(), from * 60, to * 60)
    private fun week(mode: ModeId, vararg slots: Slot) = GuardSettings().withRules(mode, ModeRules(slots = slots.toList()))
    private fun GuardSettings.on(day: Int, hour: Int, minute: Int = 0) = modeAt(at(day, hour, minute), zone)?.mode

    @Test fun `the timetable table`() {
        val day = week(ModeId.LECTURE, slot(9, 11, 1, 3))
        val night = week(ModeId.SLEEP, slot(23, 7, 7))
        val table = listOf(
            Triple(day, 1 to 8, null), Triple(day, 1 to 9, ModeId.LECTURE), Triple(day, 1 to 10, ModeId.LECTURE),
            Triple(day, 1 to 11, null), Triple(day, 2 to 10, null), Triple(day, 3 to 10, ModeId.LECTURE),
            // Sunday night runs into Monday morning, and no other night does.
            Triple(night, 7 to 22, null), Triple(night, 7 to 23, ModeId.SLEEP), Triple(night, 8 to 3, ModeId.SLEEP),
            Triple(night, 8 to 7, null), Triple(night, 1 to 3, ModeId.SLEEP), Triple(night, 2 to 3, null),
        )
        table.forEachIndexed { i, (settings, time, mode) -> assertEquals("row $i", mode, settings.on(time.first, time.second)) }
    }

    @Test fun `the same hours are the same hours in another time zone`() {
        val london = ZoneId.of("Europe/London")
        val settings = week(ModeId.LECTURE, slot(9, 11, 1))
        assertEquals(ModeId.LECTURE, settings.modeAt(at(1, 10, where = london), london)?.mode)
        assertNull(settings.modeAt(at(1, 10), london))
    }

    @Test fun `of two times of the week the later-started wins, and a hand-started one beats both`() {
        val settings = week(ModeId.LECTURE, slot(9, 13, 1)).withRules(ModeId.EXAM, ModeRules(slots = listOf(slot(10, 11, 1))))
        assertEquals(ModeId.LECTURE, settings.on(1, 9, 30))
        assertEquals(ModeId.EXAM, settings.on(1, 10, 30))
        assertEquals(ModeId.LECTURE, settings.on(1, 12))
        val hand = settings.startFor(ModeId.SLEEP, 60, at(1, 10, 15))
        assertEquals(ModeId.SLEEP, hand.on(1, 10, 30))
        assertEquals(ModeId.LECTURE, hand.on(1, 11, 15))
    }

    @Test fun `ending early skips the rest of that time, not the next one`() {
        val settings = week(ModeId.LECTURE, slot(9, 11, 1, 2), slot(12, 13, 1)).endMode(at(1, 9, 30))
        assertNull(settings.on(1, 10))
        assertEquals(ModeId.LECTURE, settings.on(1, 12, 30))
        assertEquals(ModeId.LECTURE, settings.on(2, 10))
        // Over midnight the morning half is skipped too.
        val night = week(ModeId.SLEEP, slot(23, 7, 1, 2)).endMode(at(1, 23, 30))
        assertNull(night.on(2, 3))
        assertEquals(ModeId.SLEEP, night.on(2, 23, 30))
    }

    @Test fun `started by hand it ends by itself, for a length or until a time`() {
        val now = at(1, 10)
        val hour = GuardSettings(guardOn = false).startFor(ModeId.EXAM, 45, now)
        assertEquals(true, hour.guardOn)
        assertEquals(at(1, 10, 45), hour.modeAt(now, zone)?.until)
        assertNull(hour.modeAt(at(1, 10, 45), zone))
        // A time already past today is tomorrow's.
        assertEquals(at(2, 7), GuardSettings().startUntil(ModeId.SLEEP, 7 * 60, now, zone).modeAt(now, zone)?.until)
        // The clock put back by days doesn't stretch it over them.
        assertNull(hour.modeAt(at(1, 10) - 3 * 24 * 3_600_000L, zone))
    }

    @Test fun `the usual one is the last one used, for as long as it was last given`() {
        val now = at(1, 10)
        assertEquals(ModeNow(ModeId.LECTURE, now, at(1, 11)), GuardSettings().startUsual(now, zone).modeAt(now, zone))
        val exam = GuardSettings().startFor(ModeId.EXAM, 120, now).endMode(now + 1)
        assertEquals(ModeNow(ModeId.EXAM, now + 2, now + 2 + 7_200_000), exam.startUsual(now + 2, zone).modeAt(now + 2, zone))
        val until = GuardSettings().startUntil(ModeId.LECTURE, 16 * 60, now, zone).endMode(now + 1)
        assertEquals(at(1, 16), until.startUsual(now + 2, zone).modeAt(now + 2, zone)?.until)
    }

    @Test fun `only picked people outside the mode rest, and only what it says is changed`() {
        val people = listOf(
            Contact(1, "In", modes = setOf(ModeId.EXAM)), Contact(2, "Out"), Contact(3, "Hidden", tier = Tier.PRIVATE),
            Contact(4, "Off", enabled = false),
        )
        val settings = GuardSettings(codesThrough = true, urgentThrough = true)
        val now = at(1, 10)
        assertEquals(people to settings, settings.inMode(people, now, zone))
        val exam = settings.startFor(ModeId.EXAM, 60, now)
        val (rested, quiet) = exam.inMode(people, now, zone)
        assertEquals(listOf(people[0], people[1].copy(enabled = false, backAt = at(1, 11), resting = true), people[2], people[3]), rested)
        assertEquals(exam.copy(codesThrough = false, urgentThrough = false), quiet)
        assertEquals(true, settings.startFor(ModeId.LECTURE, 60, now).inMode(people, now, zone).second.codesThrough)
    }
}
