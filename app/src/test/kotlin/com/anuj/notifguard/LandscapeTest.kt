package com.anuj.notifguard

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import com.anuj.notifguard.ui.NotifGuardApp
import com.anuj.notifguard.ui.components.Camera
import com.anuj.notifguard.ui.components.LocalCamera
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.data.Chat
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A phone on its side: the camera's cut-out on the left, the navigation buttons on the right. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w832dp-h384dp-land-450dpi")
class LandscapeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val cutout = 34
    private val buttons = 48

    private fun view(): View = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view

    private fun turn() {
        val view = view()
        val dp = view.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        compose.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(px(cutout), 0, 0, 0))
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px(24), 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, px(buttons), 0))
                .build()
            ViewCompat.dispatchApplyWindowInsets(view.rootView, insets)
        }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        turn()
        view().saveScreenshot(name)
    }

    private fun assertClear(vararg texts: String) = texts.forEach {
        val bounds = compose.onNodeWithText(it).getUnclippedBoundsInRoot()
        assertTrue("$it at $bounds", bounds.left >= (cutout - 0.5f).dp && bounds.right <= (832 - buttons + 0.5f).dp)
    }

    private fun open(text: Float = 1f, graph: FakeGraph = Demo.graph(), vault: FakeVault = FakeVault()) {
        // On its side the hole isn't at the top, so cords come from the middle of that edge.
        compose.show {
            CompositionLocalProvider(
                LocalCamera provides Camera(416.dp, 0.dp, false),
                LocalDensity provides Density(LocalDensity.current.density, text),
            ) { NotifGuardApp(graph, vault) { _, _, _, _ -> } }
        }
        turn()
    }

    @Test fun home() {
        open()
        shot("land-home")
        assertClear("Rahul", "Guard on")
    }

    @Test fun editor() {
        open()
        compose.onNodeWithContentDescription("Edit Rahul").performClick()
        shot("land-editor")
        assertClear("Link a recent chat", "Person", "Private")
    }

    @Test fun settings() {
        open()
        compose.onNodeWithContentDescription("Settings tab").performClick()
        shot("land-settings")
        assertClear("Everyone else", "Leave in the shade", "Move to the Quiet box")
    }

    @Test fun `settings with large text`() {
        open(text = 1.5f)
        compose.onNodeWithContentDescription("Settings tab").performClick()
        shot("land-settings-large")
        assertClear("Leave in the shade", "Move to the Quiet box")
    }

    private fun answerable() = Demo.graph().also {
        it.answerable.value = setOf(Chat(1, AppNames.WHATSAPP, null, "key-1"), Chat(4, AppNames.WHATSAPP, null, "key-22"))
    }

    private fun assertInView(vararg texts: String) = texts.forEach {
        val bounds = compose.onNodeWithText(it).getUnclippedBoundsInRoot()
        assertTrue("$it at $bounds", bounds.top >= 24.dp && bounds.bottom <= 384.dp && bounds.bottom - bounds.top >= 20.dp)
        assertClear(it)
    }

    private fun answering(text: Float, suffix: String) {
        open(text, answerable(), FakeVault(succeeds = true))
        compose.onNodeWithContentDescription("Reply to Rahul").performScrollTo().performClick()
        shot("land-replies-sheet$suffix")
        assertInView("Send", "Your reply")
        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNodeWithContentDescription("Open private messages").performScrollTo().performClick()
        shot("land-replies-vault$suffix")
        assertInView("Send", "Your reply")
        // No room for the row here: what he is answering matters more.
        compose.onNodeWithContentDescription("Use On my way").assertDoesNotExist()
    }

    @Test fun `quick replies leave the field in view`() = answering(1f, "")

    @Test fun `quick replies leave the field in view with large text`() = answering(1.5f, "-large")
}
