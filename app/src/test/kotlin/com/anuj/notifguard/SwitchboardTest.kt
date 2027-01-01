package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.OthersMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Everyone else" on Settings: two plates and a cord between them. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class SwitchboardTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val shade = "Leave in the shade"
    private val box = "Move to the Quiet box"
    private val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

    private fun open(fontScale: Float? = null) = Demo.graph().also {
        compose.launch(it, fontScale = fontScale)
        compose.tapLabel("Settings tab")
    }

    private fun bounds(text: String) = compose.onNodeWithText(text).getUnclippedBoundsInRoot()

    @Test fun `a tap on either plate chooses it and is saved`() {
        val graph = open()
        compose.onNodeWithText(shade).assert(radio).assertIsSelected()
        compose.onNodeWithText(box).assert(radio).assertIsNotSelected()
        compose.tap(box)
        assertEquals(OthersMode.TUCK_AWAY, graph.repository.settings.value.othersMode)
        compose.onNodeWithText(box).assertIsSelected()
        compose.onNodeWithText(shade).assertIsNotSelected()
        compose.tap(shade)
        assertEquals(OthersMode.SILENCE, graph.repository.settings.value.othersMode)
    }

    @Test fun `the whole plate is read as one, title and line together`() {
        open()
        compose.onNodeWithText("Still there, without a sound").assert(radio).assertIsSelected()
        compose.onNodeWithText("Kept in this app instead").assert(radio)
    }

    @Test fun `the plates stand side by side`() {
        open()
        val a = bounds(shade)
        val b = bounds(box)
        assertEquals(a.top, b.top)
        assertEquals(a.bottom, b.bottom)
        assertTrue(a.right <= b.left)
    }

    @Test fun `at large text they stack, with a lane left for the cord`() {
        val graph = open(fontScale = 1.5f)
        val a = bounds(shade)
        val b = bounds(box)
        assertTrue(a.bottom <= b.top)
        assertEquals(a.left, b.left)
        assertTrue(a.left >= 24.dp + 60.dp)
        compose.tap(box, scroll = true)
        assertEquals(OthersMode.TUCK_AWAY, graph.repository.settings.value.othersMode)
    }
}
