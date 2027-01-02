package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The plug at the top of a person's page. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class EditorWireTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val graph = Demo.graph()

    private fun open() {
        compose.launch(graph)
        compose.tapLabel("Edit Rahul")
    }

    private fun plug() = compose.onNodeWithContentDescription("Rahul's plug")
    private fun state() = plug().fetchSemanticsNode().config[SemanticsProperties.StateDescription]

    /** The middle of the socket: 32 dp into the plug's space from its top left. */
    private fun socket(): Offset {
        val space = plug().fetchSemanticsNode().boundsInRoot
        val d = compose.density.density
        return Offset(space.left + 32 * d, space.top + 32 * d)
    }

    private fun pull(from: Offset, vararg by: Pair<Int, Int>, lift: Boolean = true) {
        compose.onAllNodes(isRoot()).onFirst().performTouchInput {
            down(from)
            for ((x, y) in by) repeat(8) { moveBy(Offset(x.dp.toPx() / 8, y.dp.toPx() / 8), 16) }
            if (lift) up()
        }
        compose.waitForIdle()
    }

    /** Where the switch and the saved person stand. */
    private fun saved() = graph.repository.contacts.value.first { it.name == "Rahul" }.enabled
    private fun below() = compose.onNodeWithText("Chats that reach you as Rahul").fetchSemanticsNode().boundsInRoot.top

    @Test fun `pulling the plug out switches them off on the page only, and pushing it in on`() {
        open()
        val at = socket()
        val top = below()
        compose.onNodeWithText("Switched off").assertDoesNotExist()
        pull(at, -60 to 30)
        assertEquals("Switched off", state())
        compose.onNodeWithText("Switched off").assertIsDisplayed()
        compose.onNodeWithContentDescription("Save").assertIsDisplayed()
        assertEquals("not saved by itself", true, saved())
        assertEquals("nothing below moved but for the save bar", top, below(), 0.5f)
        // It hangs 36 to the right and 30 down.
        pull(at + Offset(36f, 30f) * compose.density.density, -36 to -30)
        assertEquals("Plugged in", state())
        compose.onNodeWithContentDescription("Save").assertDoesNotExist()
    }

    @Test fun `a small tug leaves it in`() {
        open()
        pull(socket(), -18 to 0)
        assertEquals("Plugged in", state())
        compose.onNodeWithContentDescription("Save").assertDoesNotExist()
    }

    @Test fun `who can't pull has it as an action`() {
        open()
        val action = plug().fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        assertEquals("Unplug, switch off", action.label)
        compose.runOnIdle { action.action() }
        compose.waitForIdle()
        assertEquals("Switched off", state())
        assertEquals("Plug in, switch on", plug().fetchSemanticsNode().config[SemanticsActions.CustomActions].single().label)
    }

    @Test fun `the name can still be typed in, plugged or not`() {
        open()
        pull(socket(), 0 to 60)
        assertEquals("Switched off", state())
        compose.field("Name").performClick().assertIsFocused()
    }

    @Test fun `somebody new has nothing to pull`() {
        compose.launch(graph)
        compose.tap("Add someone", scroll = true)
        compose.tap("Type it in")
        compose.onNodeWithContentDescription("Plug").assertDoesNotExist()
    }

    @Test fun pictures() {
        open()
        val at = socket()
        pull(at, -150 to 40, lift = false)
        compose.shot("wires-4-editor-pulled")
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
        compose.shot("wires-5-editor-off")
    }
}
