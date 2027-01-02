package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.Habit
import com.anuj.notifguard.core.HabitDay
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.ModeId
import com.anuj.notifguard.core.ModeRun
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.ChatHabit
import com.anuj.notifguard.data.SeenSender
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class HabitScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val today = Habit.day(System.currentTimeMillis())

    private fun habit(id: Long, name: String, opens: Int = 2, group: Boolean = false) = ChatHabit(
        SeenSender(id, AppNames.WHATSAPP, name, group, listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, name)), System.currentTimeMillis() - id * 60_000),
        (0..2).map { HabitDay(today - it, opens = opens) },
    )

    private fun graph(vararg habits: ChatHabit) = Demo.graph().apply { repository.habits.kept.value = habits.toList() }

    private fun count(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size

    private val line = "You often open Neha's messages"

    @Test fun `one suggestion at a time, the most opened first`() {
        compose.launch(graph(habit(1, "Neha", opens = 3), habit(2, "Dev")))
        compose.onNodeWithText(line).performScrollTo().assertIsDisplayed()
        assertEquals(1, count("You often open"))
    }

    @Test fun `plugging in picks them, and Undo takes them out`() {
        val graph = graph(habit(1, "Neha"))
        compose.launch(graph)
        compose.tap("Plug in", scroll = true)
        val saved = graph.repository.contacts.value.single { it.name == "Neha" }
        assertEquals(Tier.PICKED, saved.tier)
        assertEquals(ContactKind.PERSON, saved.kind)
        assertEquals(graph.repository.habits.kept.value.single().chat.handles, saved.handles)
        compose.onNodeWithText("Neha can reach you now").performScrollTo().assertIsDisplayed()
        assertEquals(0, count(line))
        compose.tap("Undo", scroll = true)
        assertEquals(4, graph.repository.contacts.value.size)
    }

    @Test fun `not now takes the line away`() {
        val graph = graph(habit(1, "Neha"))
        compose.launch(graph)
        compose.tap("Not now", scroll = true)
        assertEquals(0, count(line))
        assertEquals(1, graph.repository.habits.kept.value.single().notNows)
    }

    @Test fun `a group is worded as one`() {
        compose.launch(graph(habit(1, "Mess Committee", group = true)))
        compose.onNodeWithText("You often open messages in Mess Committee").assertExists()
    }

    private fun none(change: FakeGraph.() -> Unit) {
        compose.launch(graph(habit(1, "Neha")).apply(change))
        assertEquals(0, count(line))
    }

    @Test fun `none while the guard is off`() = none { repository.settings.value = repository.settings.value.guard(false) }

    @Test fun `none while locked`() = none { repository.locked.value = true }

    @Test fun `none during a mode`() = none {
        repository.settings.value = repository.settings.value.copy(modeRun = ModeRun(ModeId.LECTURE, System.currentTimeMillis() - 1_000, System.currentTimeMillis() + 3_600_000))
    }

    @Test fun `none with nobody picked`() = none { repository.contacts.value = emptyList() }

    @Test fun `never a private person, nor a group named after them`() {
        compose.launch(graph(habit(1, Demo.PRIVATE_NAME), habit(2, "${Demo.PRIVATE_NAME} and me", group = true)))
        assertEquals(0, count("You often open"))
        compose.tapLabel("Add someone", scroll = true)
        assertEquals(0, count("Priya"))
        assertEquals(0, count("You open these most"))
    }

    @Test fun `the sheet lists up to three of them first, and not twice`() {
        val graph = graph(habit(1, "Sneha Iyer", opens = 5), habit(2, "Neha", opens = 4), habit(3, "Dev", opens = 3), habit(4, "Isha"))
        compose.launch(graph)
        compose.tapLabel("Add someone", scroll = true)
        compose.onNodeWithText("You open these most").assertIsDisplayed()
        assertEquals(1, compose.onAllNodesWithText("Sneha Iyer").fetchSemanticsNodes().size)
        assertEquals(0, count("Isha"))
        compose.shot("habit-3-sheet")
        compose.tap("Sneha Iyer")
        assertEquals(graph.repository.seen.value[1].handles, graph.repository.contacts.value.single { it.name == "Sneha Iyer" }.handles)
        // The row stays where it was, ticked, beside Rahul's: a second one of hers would make three.
        compose.onNodeWithText("You open these most").assertIsDisplayed()
        assertEquals(2, compose.onAllNodesWithText("Can reach you").fetchSemanticsNodes().size)
    }

    @Test fun `the sheet has no such section with nothing to put in it`() {
        compose.launch(graph())
        compose.tapLabel("Add someone", scroll = true)
        assertEquals(0, count("You open these most"))
    }

    @Test fun `opening a chat from the Quiet box counts`() {
        val graph = Demo.graph()
        graph.repository.seen.value += SeenSender(9, AppNames.WHATSAPP, "Mummy's Kitchen", false, listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Mummy's Kitchen")), 1)
        compose.launch(graph)
        compose.tap("Quiet box")
        compose.tap("WhatsApp", scroll = true)
        compose.tap("Mummy's Kitchen", scroll = true)
        compose.onAllNodesWithText("Open chat")[0].performScrollTo().performClick()
        compose.waitForIdle()
        val message = graph.repository.stored.value.single { it.senderName == "Mummy's Kitchen" }
        assertEquals(listOf(Triple("Mummy's Kitchen", false, message.time)), graph.repository.habits.signals)
    }

    @Test fun pictures() {
        compose.launch(graph(habit(1, "Neha")))
        compose.onNodeWithText("Not now").performScrollTo()
        compose.shot("habit-1-home")
    }

    @Test fun `pictures with large text`() {
        compose.launch(graph(habit(1, "Venkatanarasimharajuvaripeta Subramaniam")), fontScale = 1.6f)
        compose.onNodeWithText("Not now").performScrollTo()
        compose.shot("habit-2-home-large")
    }

    @Test fun `the sheet with large text`() {
        compose.launch(graph(habit(1, "Neha"), habit(2, "Venkatanarasimharajuvaripeta Subramaniam")), fontScale = 1.6f)
        compose.tapLabel("Add someone", scroll = true)
        compose.shot("habit-4-sheet-large")
    }
}
