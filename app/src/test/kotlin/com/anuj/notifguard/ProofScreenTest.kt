package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import com.anuj.notifguard.service.FakeBench
import com.anuj.notifguard.service.ProofRecord
import com.anuj.notifguard.ui.screens.ProofScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class ProofScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val bench = FakeBench().apply { now = Long.MAX_VALUE / 2 }

    private fun pass() {
        compose.mainClock.advanceTimeBy(10_000)
        compose.waitForIdle()
    }

    private fun seen(text: String) = compose.onNodeWithText(text, substring = true).performScrollTo().assertIsDisplayed()

    @Test fun `nothing runs until the button is pressed, then each check says how it went`() {
        compose.show { ProofScreen(Demo.graph(), {}, bench) }
        pass()
        assertEquals(0, bench.posts.size)
        assertEquals(0, bench.announced.size)
        compose.tap("Prove it on this phone")
        pass()
        seen("Notification access: Pass")
        seen("Everyone's sounds: Pass")
        seen("Did you see and hear it?")
        compose.tap("Yes", scroll = true)
        pass()
        seen("Sample ping and banner: Pass")
        val line = ProofRecord(RuntimeEnvironment.getApplication()).line()!!
        assertTrue(line, line.startsWith("Last proved ") && line.endsWith(", all fine"))
    }

    @Test fun `screenshot of a run with something to fix`() {
        bench.phone = bench.phone.copy(access = bench.phone.access.copy(overlay = false))
        bench.tells = false
        compose.show { ProofScreen(Demo.graph(), {}, bench) }
        compose.tap("Prove it on this phone")
        pass()
        compose.shot("proof")
    }

    @Test fun `a failed check offers the page that fixes it`() {
        bench.phone = bench.phone.copy(access = bench.phone.access.copy(overlay = false))
        compose.show { ProofScreen(Demo.graph(), {}, bench) }
        compose.tap("Prove it on this phone")
        pass()
        seen("Banners over other apps: Fail")
        compose.tap("Open settings", scroll = true)
        assertEquals("fake.overlay", shadowOf(compose.activity).nextStartedActivity.action)
    }

    @Test fun `leaving the page half way gives the mute back`() {
        var there by mutableStateOf(true)
        bench.arrives = false
        compose.show { if (there) ProofScreen(Demo.graph(), {}, bench) }
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Prove it on this phone").performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(100)
        assertTrue(bench.lifted)
        compose.runOnUiThread { there = false }
        // Well inside the time a test is waited for, so only leaving can have done it.
        repeat(5) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        assertEquals("the page is gone", 0, compose.onAllNodesWithText("Prove it").fetchSemanticsNodes().size)
        assertFalse(bench.lifted)
    }

    @Test fun `the page says nothing about anybody private`() {
        val graph = Demo.graph()
        compose.show { ProofScreen(graph, {}, bench) }
        compose.tap("Prove it on this phone")
        pass()
        listOf("Private", "private", Demo.PRIVATE_NAME).forEach {
            assertEquals(0, compose.onAllNodes(hasText(it, substring = true)).fetchSemanticsNodes().size)
        }
    }

    @Test fun `Settings says when it was last proved, and leads to the page by way of setup`() {
        ProofRecord(RuntimeEnvironment.getApplication()).save("all fine", 1_799_000_000_000)
        compose.launch(Demo.graph())
        compose.tapLabel("Settings tab")
        compose.tap("Last proved 3 Jan, all fine", scroll = true)
        compose.tap("Last proved 3 Jan, all fine", scroll = true)
        assertEquals(1, compose.onAllNodesWithText("Prove it").fetchSemanticsNodes().size)
    }

    @Test fun `setup offers the proof before there is one`() {
        compose.launch(Demo.graph())
        compose.tapLabel("Settings tab")
        compose.tap("Run setup again", scroll = true)
        compose.tap("Prove it on this phone", scroll = true)
        assertEquals(1, compose.onAllNodesWithText("Prove it").fetchSemanticsNodes().size)
    }
}
