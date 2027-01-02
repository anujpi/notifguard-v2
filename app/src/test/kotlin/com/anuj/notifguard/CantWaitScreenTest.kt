package com.anuj.notifguard

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.ui.screens.whatElse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class CantWaitScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val graph = Demo.graph()
    private fun rahul() = graph.repository.contacts.value.first { it.name == "Rahul" }

    @Test fun `both are off at first and can be switched on`() {
        compose.launch(graph)
        compose.tapLabel("Settings tab")
        assertFalse(graph.repository.settings.value.let { it.atDoor || it.moneyOut })
        compose.tap("What else gets through", scroll = true)
        compose.tap("At the door", scroll = true)
        compose.tap("Money out", scroll = true)
        assertTrue(graph.repository.settings.value.let { it.atDoor && it.moneyOut })
        compose.shot("through-cant-wait")
        assertEquals("Door, money", whatElse(GuardSettings(allowReminders = false, atDoor = true, moneyOut = true)))
    }

    @Test fun `ringing on a second call is saved with the person`() {
        compose.launch(graph)
        compose.tapLabel("Edit Rahul")
        compose.tap("Ring if they call twice", scroll = true)
        compose.tap("Save")
        assertTrue(rahul().ringTwice)
    }

    @Test fun `a private person is not offered it`() {
        compose.launch(graph)
        compose.tapLabel("Edit Rahul")
        compose.onNodeWithText("Ring if they call twice").performScrollTo()
        compose.tap("Private", scroll = true)
        compose.onNodeWithText("Ring if they call twice").assertDoesNotExist()
    }
}
