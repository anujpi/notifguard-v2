package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class GettingThroughScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `both switches are off at first and can be switched on`() {
        val graph = Demo.graph()
        val settings = { graph.repository.settings.value }
        compose.launch(graph)
        compose.tapLabel("Settings tab")
        assertFalse(settings().urgentThrough || settings().codesThrough)
        compose.tap("What else gets through", scroll = true)
        compose.tap("Someone keeps trying", scroll = true)
        compose.tap("One-time codes", scroll = true)
        assertEquals(true, settings().urgentThrough && settings().codesThrough)
        compose.shot("settings-getting-through")
    }
}
