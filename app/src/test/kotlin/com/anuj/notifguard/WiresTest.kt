package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.AppWay
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.components.patch
import com.anuj.notifguard.ui.components.patchSocket
import com.anuj.notifguard.ui.theme.cord
import com.anuj.notifguard.core.OthersMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pulling plugs out and pushing them back in. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class WiresTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val graph = Demo.graph()
    private fun rahul() = graph.repository.contacts.value.first { it.name == "Rahul" }.enabled

    /** Rahul's socket, in the page: 77 dp from the right, in the middle of his name's line. */
    private fun socket(): Offset {
        val row = compose.onNodeWithContentDescription("Edit Rahul").fetchSemanticsNode().boundsInRoot
        val d = compose.density.density
        return Offset(row.right - 77 * d, row.top + (8 + 22) * d)
    }

    private fun pull(from: Offset, vararg by: Pair<Int, Int>, lift: Boolean = true, before: TouchInjectionScope.() -> Unit = {}) {
        compose.onRoot().performTouchInput {
            down(from)
            before()
            for ((x, y) in by) repeat(8) { moveBy(Offset(x.dp.toPx() / 8, y.dp.toPx() / 8), 16) }
            if (lift) up()
        }
        compose.waitForIdle()
    }

    @Test fun `pulling somebody's plug out switches them off, and pushing it back in on`() {
        compose.launch(graph)
        val at = socket()
        val before = graph.repository.contacts.value
        compose.onNodeWithText("Pull a plug out to switch someone off.").assertExists()
        pull(at, 30 to 0, -60 to 70)
        assertFalse(rahul())
        assertEquals("nobody else", before.filter { it.name != "Rahul" }, graph.repository.contacts.value.filter { it.name != "Rahul" })
        compose.onNodeWithText("Switched off").assertIsDisplayed()
        // It hangs 18 to the right and 15 down, and the finger's first movement only takes hold of it.
        val slop = compose.activity.let { android.view.ViewConfiguration.get(it).scaledTouchSlop / compose.density.density }
        pull(at + Offset(18f, 15f) * compose.density.density, -(18 + slop.toInt()) to 0, 0 to -15)
        assertTrue(rahul())
        // It stays for this visit, so that no row jumps, and is gone at the next.
        compose.tapLabel("Inbox tab")
        compose.tapLabel("Home tab")
        compose.onNodeWithText("Pull a plug out to switch someone off.").assertDoesNotExist()
    }

    @Test fun `a small tug leaves it in, and a stroke down there scrolls`() {
        compose.launch(graph)
        val at = socket()
        pull(at, 20 to 0)
        assertTrue(rahul())
        pull(at, 0 to -120)
        assertTrue(rahul())
        assertTrue("scrolled", socket().y < at.y)
        // And a tap still opens the editor.
        compose.tapLabel("Edit Rahul")
        compose.onNodeWithText("Chats that reach you as Rahul").assertIsDisplayed()
    }

    @Test fun `held for a moment it comes along in any direction`() {
        compose.launch(graph)
        pull(socket(), 0 to 90) { advanceEventTime(700) }
        assertFalse(rahul())
        compose.onNodeWithText("Chats that reach you as Rahul").assertDoesNotExist()
    }

    @Test fun `who can't pull has it as an action`() {
        compose.launch(graph)
        val label = compose.onNodeWithContentDescription("Edit Rahul").fetchSemanticsNode().config[SemanticsActions.CustomActions].single()
        assertEquals("Unplug, switch off", label.label)
        compose.runOnIdle { label.action() }
        compose.waitForIdle()
        assertFalse(rahul())
    }

    @Test fun `with nobody picked, plugging in the spare one adds somebody`() {
        graph.repository.contacts.value = emptyList()
        compose.launch(graph)
        val d = compose.density.density
        val line = compose.onNodeWithText("Pick who can reach you").fetchSemanticsNode().boundsInRoot
        val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.right
        pull(Offset(width - (77 - 18) * d, line.center.y + 15 * d), -30 to 0, 0 to -15)
        compose.tap("Type it in")
        compose.onNodeWithText("Link a recent chat").assertExists()
    }

    private fun board() = compose.onNodeWithTag("switchboard").fetchSemanticsNode().boundsInRoot

    @Test fun `the others' plug goes into the other socket, and back where it was if let go elsewhere`() {
        compose.launch(graph)
        compose.tapLabel("Settings tab")
        val b = board()
        val d = compose.density.density
        fun mode() = graph.repository.settings.value.othersMode
        assertEquals(OthersMode.SILENCE, mode())
        val y = b.top + (56 + 64 + 26 - 18) * d
        val left = Offset(b.left + (b.width - 12 * d) / 4, y)
        val right = Offset(b.right - (b.width - 12 * d) / 4, y)
        pull(left, 40 to -50)
        assertEquals("over neither", OthersMode.SILENCE, mode())
        pull(left, 90 to -40, 90 to 50)
        assertEquals(OthersMode.TUCK_AWAY, mode())
        pull(right, -90 to -40, -90 to 50)
        assertEquals(OthersMode.SILENCE, mode())
        // A stroke beside the plug is the page's.
        pull(Offset(b.center.x, b.bottom - 20 * d), 0 to -100)
        assertEquals(OthersMode.SILENCE, mode())
        assertTrue(board().top < b.top)
    }

    @Test fun `an app's plug is pulled into another socket`() {
        compose.launch(graph)
        compose.tapLabel("Settings tab")
        compose.tap("App by app", scroll = true)
        fun way() = graph.repository.settings.value.way("com.instagram.android")
        val from = compose.onNodeWithContentDescription("Instagram: Shade").fetchSemanticsNode().boundsInRoot.center
        pull(from, 12 to 0)
        assertEquals(AppWay.SHADE, way())
        pull(from, 65 to 0)
        assertEquals(AppWay.QUIET, way())
        assertEquals("only that one", AppWay.SHADE, graph.repository.settings.value.way("com.whatsapp"))
        pull(from + Offset(48 * compose.density.density, 0f), -130 to 0)
        assertEquals(AppWay.SOUND, way())
    }

    @Test fun `a light runs down the cord of whoever just wrote`() {
        val pulse = com.anuj.notifguard.ui.components.Pulse()
        val cords = listOf(com.anuj.notifguard.core.Aura.EMBER, com.anuj.notifguard.core.Aura.OCEAN)
        compose.mainClock.autoAdvance = false
        compose.show {
            val patch = com.anuj.notifguard.ui.components.rememberPatch(
                androidx.compose.runtime.remember { cords.mapIndexed { i, a -> com.anuj.notifguard.ui.components.PatchCord(i + 1L, a.cord, group = i == 0) } },
            )
            androidx.compose.runtime.LaunchedEffect(Unit) { pulse.send(2) }
            androidx.compose.foundation.layout.Column(
                Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF0F5240))
                    .patch(patch, LocalCamera.current, androidx.compose.ui.graphics.Color.White, false, pulse = pulse),
            ) {
                for (i in 1L..2L) androidx.compose.foundation.layout.Spacer(Modifier.height(280.dp).patchSocket(patch, i))
            }
        }
        compose.mainClock.advanceTimeBy(200)
        compose.shot("wires-6-light")
        compose.mainClock.advanceTimeBy(800)
        compose.mainClock.autoAdvance = true
        compose.shot("wires-7-light-gone")
    }

    @Test fun pictures() {
        compose.launch(graph)
        val at = socket()
        pull(at, 30 to 0, -150 to 90, lift = false)
        compose.shot("wires-1-home-pulled")
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
        compose.shot("wires-2-home-let-go")
        compose.tapLabel("Settings tab")
        val b = board()
        pull(Offset(b.left + (b.width - 12 * compose.density.density) / 4, b.top + 128 * compose.density.density), 90 to -30, lift = false)
        compose.shot("wires-3-settings-pulled")
        compose.onRoot().performTouchInput { up() }
    }
}
