package com.anuj.notifguard

import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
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
        compose.tap("Feedback", scroll = true)
        compose.onNodeWithText("Send feedback").assertDoesNotExist()
        compose.shot("feedback")
        compose.tap("Report on GitHub")
        assertEquals("https://github.com/anujpi/notifguard-v2/issues/new/choose", opened())
        val about = aboutPhone(compose.activity)
        assertTrue(about, about.startsWith("NotifGuard 1."))
        compose.onNodeWithText(about).assertExists()
        compose.tap("Copy")
        val clip = compose.activity.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertEquals(about, clip.getItemAt(0).text)
    }

    @Test fun `with an address the form has a button too`() {
        compose.show { FeedbackScreen({}, form = "https://forms.gle/abc") }
        compose.shot("feedback-form")
        compose.tap("Send feedback")
        assertEquals("https://forms.gle/abc", opened())
    }
}
