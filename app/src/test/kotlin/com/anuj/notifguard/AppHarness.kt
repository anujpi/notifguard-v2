package com.anuj.notifguard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.anuj.notifguard.overlay.PrivateAnimationPreview
import com.anuj.notifguard.ui.NotifGuardApp
import com.anuj.notifguard.ui.components.Camera
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.theme.GuardTheme
import com.anuj.notifguard.ui.theme.LocalReducedMotion

const val PHONE = "w384dp-h832dp-450dpi"

// A phone like his: a centred punch hole in a 34 dp status bar, and the gesture bar below.
private const val STATUS = 34
private const val GESTURE = 24
private const val LENS_Y = 17

fun ComposeContentTestRule.launch(graph: FakeGraph, vault: FakeVault = FakeVault(), fontScale: Float? = null) =
    show(fontScale) {
        NotifGuardApp(graph, vault) { style, aura, symbol, modifier -> PrivateAnimationPreview(style, aura, symbol, modifier) }
    }

/** Any content on the phone above: theme, camera, insets. Animations jump to their end. */
fun ComposeContentTestRule.show(fontScale: Float? = null, width: Float = 384f, content: @Composable () -> Unit) {
    setContent {
        GuardTheme {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalReducedMotion provides true,
                LocalCamera provides Camera((width / 2).dp, LENS_Y.dp, true),
                LocalDensity provides Density(density.density, fontScale ?: density.fontScale),
                content = content,
            )
        }
    }
    waitForIdle()
    applyInsets()
}

private fun ComposeContentTestRule.view(): View = (onRoot().fetchSemanticsNode().root as ViewRootForTest).view

/** Robolectric has no system bars, so say what they would be. */
fun ComposeContentTestRule.applyInsets() {
    val view = view()
    val dp = view.resources.displayMetrics.density
    runOnUiThread {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (STATUS * dp).toInt(), 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (GESTURE * dp).toInt()))
            .build()
        ViewCompat.dispatchApplyWindowInsets(view.rootView, insets)
    }
    waitForIdle()
}

fun ComposeContentTestRule.tap(text: String, scroll: Boolean = false) {
    onNodeWithText(text).apply { if (scroll) performScrollTo() }.performClick()
    waitForIdle()
}

fun ComposeContentTestRule.tapLabel(label: String, scroll: Boolean = false) {
    onNodeWithContentDescription(label).apply { if (scroll) performScrollTo() }.performClick()
    waitForIdle()
}

/** Add someone, then Type it in: the editor with nobody in it. */
fun ComposeContentTestRule.addByHand() {
    tapLabel("Add someone", scroll = true)
    tap("Type it in")
}

/** Brings the row with [label] into a lazy list's window. */
fun ComposeContentTestRule.scrollToLabel(label: String) {
    onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription(label))
    waitForIdle()
}

/** The screen as he would see it, with the clock, the lens and the gesture bar on top. */
fun ComposeContentTestRule.shot(name: String) {
    applyInsets()
    view().saveScreenshot(name) { systemBars(it) }
}

private fun View.systemBars(bitmap: Bitmap) {
    val dp = resources.displayMetrics.density
    val canvas = Canvas(bitmap)
    val w = bitmap.width.toFloat()
    fun ink(x: Float, y: Float): Int {
        val c = bitmap.getPixel(x.toInt(), y.toInt())
        val light = (android.graphics.Color.red(c) * 0.299f + android.graphics.Color.green(c) * 0.587f + android.graphics.Color.blue(c) * 0.114f) > 140
        return if (light) 0xFF151817.toInt() else 0xFFF4F7F3.toInt()
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = ink(8 * dp, 20 * dp)
    paint.textSize = 14 * dp
    paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    canvas.drawText("9:04", 24 * dp, 22 * dp, paint)
    canvas.drawRoundRect(RectF(w - 46 * dp, 12 * dp, w - 24 * dp, 23 * dp), 3 * dp, 3 * dp, paint)
    paint.color = ink(8 * dp, bitmap.height - 8 * dp)
    canvas.drawRoundRect(RectF(w / 2 - 54 * dp, bitmap.height - 13 * dp, w / 2 + 54 * dp, bitmap.height - 9 * dp), 2 * dp, 2 * dp, paint)
    paint.color = 0xFF000000.toInt()
    canvas.drawCircle(w / 2, LENS_Y * dp, 7 * dp, paint)
}

/** The field a screen reader calls [label]: by its description while empty, by its state once something is in it. */
fun SemanticsNodeInteractionsProvider.field(label: String): SemanticsNodeInteraction =
    onNode(hasSetTextAction() and (hasContentDescription(label) or SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, label)))
