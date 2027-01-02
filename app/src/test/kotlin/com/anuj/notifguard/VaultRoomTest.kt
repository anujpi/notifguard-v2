package com.anuj.notifguard

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.overlay.PrivateAnimationPreview
import com.anuj.notifguard.ui.NotifGuardApp
import com.anuj.notifguard.ui.components.Camera
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.theme.GreenBoard
import com.anuj.notifguard.ui.theme.GuardTheme
import com.anuj.notifguard.ui.theme.VaultBoard
import com.anuj.notifguard.ui.theme.cord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val HIS = "w411dp-h891dp-420dpi"

/** The vault and a private person's page are the same green, much darker. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = HIS)
class VaultRoomTest {
    @get:Rule val compose = createComposeRule()
    private val graph = Demo.graph()
    private val vault = FakeVault(succeeds = true)

    private fun contrast(a: Color, b: Color): Float {
        val (high, low) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (high + 0.05f) / (low + 0.05f)
    }

    @Test fun `everything on the dark board can be read`() {
        val board = VaultBoard
        for (ground in listOf(board.ground, board.low)) {
            assertTrue(contrast(board.ink, ground) >= 4.5f)
            assertTrue(contrast(board.sub, ground) >= 4.5f)
        }
        assertTrue(contrast(board.line, board.ground) >= 3f)
        Aura.entries.forEach { assertTrue("$it", contrast(it.cord.base, board.ground) >= 3f) }
    }

    private fun launch(fontScale: Float? = null) = compose.show(fontScale, width = 411f) {
        NotifGuardApp(graph, vault) { style, aura, symbol, modifier -> PrivateAnimationPreview(style, aura, symbol, modifier) }
    }

    /** The page's own colour, at its left edge well below the bar. */
    private fun ground(): Color {
        val image = compose.onRoot().saveScreenshot("vault-probe")
        return Color(image.getPixel(3, image.height / 2))
    }

    private fun assertGround(expected: Color) = assertEquals(Integer.toHexString(expected.toArgb()), Integer.toHexString(ground().toArgb()))

    private fun edit() {
        compose.tapLabel("Open private messages", scroll = true)
        compose.onNodeWithText("Edit").performClick()
        compose.waitForIdle()
    }

    @Test fun `a picked person's page is green`() {
        launch()
        compose.tapLabel("Edit Rahul", scroll = true)
        assertGround(GreenBoard.ground)
    }

    @Test fun `the vault and a private page are dark`() {
        launch()
        compose.tapLabel("Open private messages", scroll = true)
        assertGround(VaultBoard.ground)
        compose.shot("vault-open")
        compose.onNodeWithText("Edit").performClick()
        compose.waitForIdle()
        assertGround(VaultBoard.ground)
        compose.shot("editor-private-dark")
        compose.runOnUiThread { vault.lock() }
        compose.waitForIdle()
        assertGround(VaultBoard.ground)
        compose.shot("editor-private-locked")
    }

    @Test fun `choosing Private floods the page and choosing Person floods it back, the draft kept`() {
        launch()
        compose.tapLabel("Edit Rahul", scroll = true)
        compose.field("Name").performTextReplacement("Rohan")
        compose.tap("Private")
        assertGround(VaultBoard.ground)
        compose.tap("Person")
        assertGround(GreenBoard.ground)
        compose.field("Name").assertExists()
        compose.onNodeWithText("Chats that reach you as Rohan").assertExists()
    }

    @Test fun `locked`() {
        vault.succeeds = false
        launch()
        compose.tapLabel("Open private messages", scroll = true)
        assertGround(VaultBoard.ground)
        compose.shot("vault-locked")
    }

    @Test fun `large text`() {
        launch(1.5f)
        edit()
        compose.shot("editor-private-dark-large")
        compose.tapLabel("Back")
        compose.shot("vault-large")
    }

    @Test @Config(sdk = [34], qualifiers = "w891dp-h411dp-land-420dpi")
    fun `on its side`() {
        compose.show(width = 891f) {
            NotifGuardApp(graph, vault) { style, aura, symbol, modifier -> PrivateAnimationPreview(style, aura, symbol, modifier) }
        }
        compose.tapLabel("Open private messages", scroll = true)
        compose.shot("vault-land")
    }

    @Test fun `the flood half way`() {
        compose.setContent {
            GuardTheme {
                CompositionLocalProvider(LocalCamera provides Camera(205.5.dp, 17.dp, true)) {
                    NotifGuardApp(graph, vault) { style, aura, symbol, modifier -> PrivateAnimationPreview(style, aura, symbol, modifier) }
                }
            }
        }
        compose.waitForIdle()
        compose.applyInsets()
        compose.tapLabel("Edit Rahul", scroll = true)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Private").performClick()
        compose.runOnUiThread { Snapshot.sendApplyNotifications() }
        compose.mainClock.advanceTimeBy(210)
        compose.shot("editor-flood")
        val image = compose.onRoot().saveScreenshot("vault-probe")
        // Part way: dark by the camera, still green at the far corner.
        assertEquals(VaultBoard.ground.toArgb(), image.getPixel(image.width / 2, image.height / 7))
        assertEquals(GreenBoard.ground.toArgb(), image.getPixel(3, image.height - 200))
    }
}
