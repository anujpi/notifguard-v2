package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class AgainEditorTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val graph = Demo.graph()
    private fun rahul() = graph.repository.contacts.value.first { it.name == "Rahul" }

    private fun choose(fontScale: Float?, shot: String) {
        compose.launch(graph, fontScale = fontScale)
        compose.tapLabel("Edit Rahul")
        compose.onNodeWithText("Once more, if it is still unread").performScrollTo()
        compose.tap("Ping again if I miss it", scroll = true)
        compose.onNodeWithText("Once, 10 minutes later").assertExists()
        compose.tapLabel("After 30 minutes", scroll = true)
        compose.onNodeWithText("Off at night").performScrollTo()
        compose.waitForIdle()
        compose.shot(shot)
    }

    @Test fun `turned on and set, it is saved`() {
        choose(null, "editor-14-again")
        compose.tap("Save")
        assertEquals(30, rahul().againAfter)
    }

    @Test fun `it fits large text`() = choose(1.5f, "editor-14-again-large")

    private fun late(fontScale: Float?, shot: String) {
        graph.access.current = graph.access.current.copy(onTime = false)
        compose.launch(graph, fontScale = fontScale)
        compose.tapLabel("Edit Rahul")
        compose.onNodeWithText("Ping again if I miss it").performScrollTo()
        compose.onNodeWithText("Make it on time").assertDoesNotExist()
        compose.tap("Ping again if I miss it", scroll = true)
        compose.onNodeWithText("Once, about 10 minutes later").assertExists()
        compose.onNodeWithText("Off at night").performScrollTo()
        compose.waitForIdle()
        compose.shot(shot)
    }

    @Test fun `without the permission it says so, and leads there`() {
        late(null, "editor-15-late")
        compose.tap("Make it on time", scroll = true)
        assertEquals("fake.alarms", shadowOf(compose.activity).nextStartedActivity.action)
    }

    @Test fun `being late fits large text`() = late(1.5f, "editor-15-late-large")

    @Test fun `it can be turned off again`() {
        graph.repository.contacts.value = graph.repository.contacts.value.map { if (it.id == 1L) it.copy(againAfter = 5) else it }
        compose.launch(graph)
        compose.tapLabel("Edit Rahul")
        compose.tap("Ping again if I miss it", scroll = true)
        compose.onNodeWithContentDescription("After 5 minutes").assertDoesNotExist()
        compose.tap("Save")
        assertNull(rahul().againAfter)
    }

    @Test fun `a private person is not offered it`() {
        graph.repository.contacts.value = graph.repository.contacts.value.map { if (it.id == 1L) it.copy(againAfter = 5) else it }
        compose.launch(graph)
        compose.tapLabel("Edit Rahul")
        compose.tap("Private", scroll = true)
        compose.onNodeWithText("Ping again if I miss it").assertDoesNotExist()
        compose.onNodeWithContentDescription("After 5 minutes").assertDoesNotExist()
    }
}
