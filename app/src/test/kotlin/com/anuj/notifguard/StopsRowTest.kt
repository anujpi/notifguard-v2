package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.anuj.notifguard.service.StopLine
import com.anuj.notifguard.ui.screens.StopsLine
import com.anuj.notifguard.ui.theme.GuardTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class StopsRowTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun `the line and how to fix it are shown, and the phone's doing leads to setup`() {
        var opened = 0
        val line = StopLine("Today: stopped once, last at 10:00", "Check that it is in Never sleeping apps.", phone = true)
        compose.runOnUiThread { compose.activity.setContent { GuardTheme { StopsLine(line) { opened++ } } } }
        compose.onNodeWithText(line.fix).assertIsDisplayed()
        compose.onNodeWithText(line.said).performClick()
        compose.waitForIdle()
        assertEquals(1, opened)
    }
}
