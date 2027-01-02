package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.ui.screens.whatElse
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class ThroughScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun open(graph: FakeGraph = Demo.graph(), fontScale: Float? = null): FakeGraph {
        compose.launch(graph, fontScale = fontScale)
        compose.tapLabel("Settings tab")
        compose.tap("What else gets through", scroll = true)
        return graph
    }

    @Test fun `all four are there and save, and back returns to Settings`() {
        val graph = open()
        val settings = { graph.repository.settings.value }
        compose.onNodeWithText("From people you didn't pick.").assertIsDisplayed()
        val reminders = settings().allowReminders
        compose.tap("Someone keeps trying", scroll = true)
        compose.tap("One-time codes", scroll = true)
        compose.tap("Alarms and reminders", scroll = true)
        assertEquals(true, settings().urgentThrough && settings().codesThrough)
        assertEquals(!reminders, settings().allowReminders)
        compose.tap("Words that get through", scroll = true)
        compose.onNodeWithText("No words yet").assertIsDisplayed()
        compose.tapLabel("Back")
        compose.onNodeWithText("Words that get through").assertIsDisplayed()
        compose.tapLabel("Back")
        compose.onNodeWithText("What else gets through").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(whatElse(settings())).assertIsDisplayed()
    }

    @Test fun `bank apps have a row that says how they stand`() {
        open()
        compose.onNodeWithText("Bank apps").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Never read").assertIsDisplayed()
        compose.onNodeWithText("Pings for bank alerts and any business text, unread").assertExists()
    }

    @Test fun `the Settings line says what is on`() {
        val none = GuardSettings(allowReminders = false)
        assertEquals("Nothing", whatElse(none))
        assertEquals("1 word", whatElse(none.copy(words = listOf("exam"))))
        assertEquals("Codes", whatElse(none.copy(codesThrough = true)))
        val all = GuardSettings(words = listOf("a1", "a2", "a3", "a4"), urgentThrough = true, codesThrough = true, allowReminders = true)
        assertEquals("4 words, repeats, codes, reminders", whatElse(all))
    }

    private fun shots(suffix: String, fontScale: Float?) {
        val graph = Demo.graph()
        graph.repository.settings.value = graph.repository.settings.value.copy(words = listOf("exam", "deadline"), urgentThrough = true)
        open(graph, fontScale)
        compose.shot("through$suffix")
        compose.tapLabel("Back")
        compose.onNodeWithText("Everyone else").performScrollTo()
        compose.tapLabel("Settings tab")
        compose.shot("settings${suffix}-top")
        compose.onNodeWithText("Updates and feedback").performScrollTo()
        compose.waitForIdle()
        compose.shot("settings${suffix}-bottom")
    }

    @Test fun shotsNormal() = shots("", null)

    @Test fun shotsLarge() = shots("-large", 1.5f)

    /** On the phone it is designed for, all of Settings fits in two screens. */
    @Test @Config(qualifiers = "w411dp-h891dp-420dpi") fun `Settings is two screens at most`() {
        compose.show(width = 411f) {
            com.anuj.notifguard.ui.NotifGuardApp(Demo.graph(), FakeVault()) { style, aura, symbol, modifier ->
                com.anuj.notifguard.overlay.PrivateAnimationPreview(style, aura, symbol, modifier)
            }
        }
        compose.tapLabel("Settings tab")
        compose.shot("settings-411-top")
        listOf("Still there, without a sound", "Kept in this app instead").forEach { text ->
            val lines = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
                .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(lines)
            assert(!lines.single().didOverflowHeight) { "$text is cut" }
        }
        val range = compose.onNode(androidx.compose.ui.test.hasScrollAction()).fetchSemanticsNode()
        val scroll = range.config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange]
        val density = compose.density.density
        println("Settings: window ${range.size.height / density} dp, scrolls ${scroll.maxValue() / density} dp more")
        compose.onNodeWithText("Debug log").performScrollTo()
        compose.waitForIdle()
        compose.shot("settings-411-bottom")
        assert(scroll.maxValue() <= range.size.height) { "over by ${(scroll.maxValue() - range.size.height) / density} dp" }
    }
}
