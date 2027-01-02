package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.anuj.notifguard.core.ModeId
import com.anuj.notifguard.core.Slot
import com.anuj.notifguard.core.modeAt
import com.anuj.notifguard.core.rules
import com.anuj.notifguard.core.startFor
import com.anuj.notifguard.ui.clock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class ModesScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun open(graph: FakeGraph = Demo.graph()): FakeGraph {
        compose.launch(graph)
        compose.tapLabel("Settings tab")
        compose.tap("Modes", scroll = true)
        return graph
    }

    private fun FakeGraph.on() = repository.settings.value.modeAt(System.currentTimeMillis())

    @Test fun `one tap starts a mode, the page says until when, and End stops it`() {
        val graph = open()
        compose.tap("Exam")
        compose.tapLabel("Start for 45 min", scroll = true)
        val on = graph.on()!!
        assertEquals(ModeId.EXAM, on.mode)
        assertEquals(45 * 60_000L, on.until - on.from)
        compose.onNodeWithText("Exam until ${clock(on.until)}").performScrollTo().assertIsDisplayed()
        compose.tapLabel("End Exam", scroll = true)
        assertNull(graph.on())
    }

    @Test fun `until a time is picked and started`() {
        val graph = open()
        compose.tap("Until a time", scroll = true)
        compose.tapLabel("Hour 4")
        compose.tapLabel("Minute :30")
        compose.tap("pm")
        compose.tap("Start until 4:30 pm", scroll = true)
        assertEquals("4:30 pm", clock(graph.on()!!.until))
        assertEquals(16 * 60 + 30, graph.repository.settings.value.rules(ModeId.LECTURE).until)
    }

    @Test fun `picked people are ticked, and a private one is nowhere on the page`() {
        val graph = open()
        compose.onNodeWithText("Rahul").performScrollTo().assertIsOff()
        compose.tap("Rahul", scroll = true)
        compose.onNodeWithText("Rahul").assertIsOn()
        assertEquals(setOf(ModeId.LECTURE), graph.repository.contacts.value.first { it.name == "Rahul" }.modes)
        compose.onAllNodesWithText(Demo.PRIVATE_NAME, substring = true).fetchSemanticsNodes().let { assertEquals(0, it.size) }
        compose.tap("Codes and repeat tries", scroll = true)
        assertEquals(false, graph.repository.settings.value.rules(ModeId.LECTURE).othersPass)
        compose.shot("modes")
    }

    @Test fun `a time of the week is added and removed`() {
        val graph = open()
        compose.tap("Add a time", scroll = true)
        compose.tap("Fri", scroll = true)
        compose.tap("From 9:00 am", scroll = true)
        compose.tapLabel("Hour 11")
        compose.tap("pm")
        compose.tap("Set 11:00 pm", scroll = true)
        compose.tap("To 10:00 am", scroll = true)
        compose.tapLabel("Hour 7")
        compose.tap("Set 7:00 am", scroll = true)
        compose.tap("Save this time", scroll = true)
        assertEquals(listOf(Slot(setOf(1, 2, 3, 4), 23 * 60, 7 * 60)), graph.repository.settings.value.rules(ModeId.LECTURE).slots)
        compose.tapLabel("Remove Mon, Tue, Wed, Thu, 11:00 pm to 7:00 am", scroll = true)
        assertEquals(emptyList<Slot>(), graph.repository.settings.value.rules(ModeId.LECTURE).slots)
    }

    @Test fun `Home says the mode in one line, counts who gets through, and ends it`() {
        val graph = Demo.graph()
        graph.repository.settings.value = graph.repository.settings.value.startFor(ModeId.SLEEP, 60, System.currentTimeMillis())
        compose.launch(graph)
        val until = clock(graph.on()!!.until)
        compose.onNodeWithText("Sleep until $until").assertIsDisplayed()
        compose.onNodeWithText("Nobody can reach you").assertIsDisplayed()
        compose.shot("home-mode")
        compose.tapLabel("End Sleep")
        assertNull(graph.on())
        compose.onNodeWithText("3 chats can reach you").assertIsDisplayed()
    }
}
