package com.anuj.notifguard

import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.anuj.notifguard.service.Release
import com.anuj.notifguard.service.UpdateState
import com.anuj.notifguard.ui.screens.FeedbackScreen
import com.anuj.notifguard.ui.screens.aboutPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
class FeedbackScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun opened() = shadowOf(compose.activity).nextStartedActivity.also { assertEquals(Intent.ACTION_VIEW, it.action) }.dataString

    @Test fun `from Settings, GitHub opens in the browser and the version can be copied`() {
        compose.launch(Demo.graph())
        compose.tapLabel("Settings tab")
        compose.tap("Updates and feedback", scroll = true)
        compose.onNodeWithText("Send feedback").assertDoesNotExist()
        compose.shot("feedback")
        compose.tap("Report on GitHub", scroll = true)
        assertEquals("https://github.com/anujpi/notifguard-v2/issues/new/choose", opened())
        val about = aboutPhone(compose.activity)
        assertTrue(about, about.startsWith("NotifGuard 1."))
        compose.onNodeWithText(about).assertExists()
        compose.tap("Copy", scroll = true)
        val clip = compose.activity.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertEquals(about, clip.getItemAt(0).text)
    }

    private val release = Release("9.1.0", "https://github.com/a.apk", 10)

    @Test fun `a new version is said on Home and in Settings, downloaded and handed to Android`() {
        val graph = Demo.graph()
        compose.launch(graph)
        assertEquals(listOf("now and then"), graph.updates.did)
        graph.updates.state.value = UpdateState.Found(release)
        compose.onNodeWithText("NotifGuard 9.1.0 is out").performScrollTo()
        compose.shot("update-home")
        compose.tap("NotifGuard 9.1.0 is out", scroll = true)
        compose.tap("Download")
        assertEquals("download", graph.updates.did.last())
        graph.updates.state.value = UpdateState.Loading(release, 40)
        compose.onNodeWithText("Downloading 9.1.0, 40 %").assertExists()
        graph.updates.state.value = UpdateState.Ready(release)
        graph.updates.allowed = false
        compose.shot("update-ready")
        compose.tap("Install")
        assertEquals("fake.allow", shadowOf(compose.activity).nextStartedActivity.action)
        compose.onNodeWithText("Allow NotifGuard to install apps, then come back and tap Install.").assertExists()
        graph.updates.allowed = true
        compose.tap("Install")
        assertEquals("fake.install", shadowOf(compose.activity).nextStartedActivity.action)
    }

    @Test fun `it says when there is nothing newer, and the daily look can be switched off`() {
        val graph = Demo.graph()
        compose.launch(graph)
        compose.onNodeWithText("is out", substring = true).assertDoesNotExist()
        compose.tapLabel("Settings tab")
        compose.tap("Updates and feedback", scroll = true)
        compose.tap("Check for a new version")
        assertEquals("look", graph.updates.did.last())
        graph.updates.state.value = UpdateState.Newest
        compose.onNodeWithText("There is nothing newer than what you have.").assertExists()
        compose.tap("Check once a day")
        assertEquals(false, graph.updates.auto.value)
    }

    @Test fun `with an address the form has a button too`() {
        compose.show { FeedbackScreen(Demo.graph(), {}, form = "https://forms.gle/abc") }
        compose.shot("feedback-form")
        compose.tap("Send feedback", scroll = true)
        assertEquals("https://forms.gle/abc", opened())
    }
}
