package com.anuj.notifguard.core

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitTest {
    private val today = 20_000L
    private val now = today * Habit.DAY_MILLIS + 12 * 60 * 60_000L

    private fun opens(vararg ago: Int) = ago.fold(emptyList<HabitDay>()) { days, back -> Habit.noted(days, today - back, false) }
    private fun due(days: List<HabitDay>, hiddenUntil: Long = 0, notNows: Int = 0) = Habit.due(days, hiddenUntil, notNows, now, ZoneOffset.UTC)

    @Test fun `four times on three days is enough`() {
        assertTrue(due(opens(0, 0, 1, 2)))
        assertFalse(due(opens(0, 1, 2)))
        assertFalse(due(opens(0, 0, 0, 1, 1, 1)))
    }

    @Test fun `an answer counts double`() {
        val days = Habit.noted(opens(1, 2), today, answered = true)
        assertEquals(4, Habit.times(days, today))
        assertTrue(due(days))
    }

    @Test fun `only the last fourteen days count`() {
        assertTrue(due(opens(0, 0, 1, 13)))
        assertFalse(due(opens(0, 0, 1, 14)))
    }

    @Test fun `thirty days are kept`() {
        var days = Habit.noted(emptyList(), today - 30, false)
        days = Habit.noted(days, today - 29, false)
        days = Habit.noted(days, today, false)
        assertEquals(listOf(today - 29, today), days.map { it.day })
    }

    @Test fun `not now hides it for a while, and a second time for good`() {
        val days = opens(0, 0, 1, 2)
        assertFalse(due(days, hiddenUntil = now + 1, notNows = 1))
        assertTrue(due(days, hiddenUntil = now, notNows = 1))
        assertFalse(due(days, notNows = 2))
    }

    private val priya = Contact(
        1, "Priya Nair", tier = Tier.PRIVATE, enabled = false,
        handles = listOf(Handle(AppNames.WHATSAPP, HandleType.SHORTCUT_ID, "111@lid"), Handle(null, HandleType.PHONE, "+91 98765 43210")),
    )

    private fun hers(name: String, group: Boolean = false, handle: Handle = Handle(AppNames.WHATSAPP, HandleType.NAME, name)) =
        privateIn(AppNames.WHATSAPP, name, group, listOf(handle), listOf(priya))

    @Test fun `a chat that shows or hints at a private person is theirs`() {
        assertTrue(hers("Priya Nair"))
        assertTrue(hers("Priya Nair and me", group = true))
        assertTrue(hers("Someone else", handle = Handle(AppNames.WHATSAPP, HandleType.SHORTCUT_ID, "111@lid")))
        assertTrue(hers("+91 98765 43210"))
        assertFalse(hers("Neha"))
        assertFalse(hers("Hostel B Wing", group = true))
    }
}
