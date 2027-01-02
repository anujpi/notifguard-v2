package com.anuj.notifguard

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.service.AndroidSystemAccess
import com.anuj.notifguard.service.GuardListenerService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Setup that can be finished, and ends with somebody picked. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class SetupFinishTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val none = AccessStatus(false, false, false, false)

    private fun steps(graph: FakeGraph): FakeGraph {
        graph.repository.settings.value = GuardSettings()
        compose.launch(graph)
        compose.tap("Set it up", scroll = true)
        return graph
    }

    @Test fun `adding it to the never sleeping list is remembered`() {
        val graph = steps(Demo.graph().apply { access.current = none })
        compose.tap("I've added it", scroll = true)
        assertTrue(graph.repository.settings.value.neverSleeps)
    }

    @Test fun `what was remembered is ticked when setup runs again`() {
        val graph = Demo.graph()
        graph.repository.settings.value = GuardSettings(neverSleeps = true)
        compose.launch(graph)
        compose.tap("Set it up", scroll = true)
        compose.onNodeWithContentDescription("Never put it to sleep: done").assertExists()
    }

    @Test fun `after a refusal App info comes first, in three numbered moves`() {
        steps(Demo.graph().apply { access.current = none })
        compose.onNodeWithText("1. Open App info").assertDoesNotExist()
        compose.tap("Allow access")
        compose.onNodeWithText("1. Open App info").assertExists()
        compose.onNodeWithText("2. Tap ⋮ at the top right, then Allow restricted settings").assertExists()
        compose.onNodeWithText("3. Come back here and tap Allow access").assertExists()
        val info = compose.onNodeWithText("Open App info").fetchSemanticsNode().positionInRoot
        val allow = compose.onNodeWithText("Allow access").fetchSemanticsNode().positionInRoot
        assertTrue(info.y < allow.y || (info.y == allow.y && info.x < allow.x))
        shadowOf(compose.activity).clearNextStartedActivities()
        compose.tap("Open App info")
        assertEquals("fake.appinfo", shadowOf(compose.activity).nextStartedActivity.action)
    }

    @Test fun `the originals are not on the first run, and muted chats are mentioned`() {
        steps(Demo.graph())
        compose.onNodeWithText("Hide the originals").assertDoesNotExist()
        compose.onNodeWithText("Set Lock screen to hide content", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Turn off Pop-up in WhatsApp").assertExists()
        compose.onNodeWithText("Chats muted inside WhatsApp itself send NotifGuard nothing.").assertExists()
    }

    @Test fun `Done waits for someone to be picked`() {
        val graph = steps(FakeGraph())
        compose.onNodeWithText("Done").assertDoesNotExist()
        compose.onNodeWithText("Nobody can reach you until you pick someone.").assertExists()
        compose.tap("Add someone", scroll = true)
        compose.tap("From your contacts")
        compose.onNodeWithText("Done").assertDoesNotExist()
    }

    @Test fun `picking someone in the sheet brings Done`() {
        val graph = Demo.graph()
        graph.repository.contacts.value = emptyList()
        steps(graph)
        compose.tap("Add someone", scroll = true)
        compose.tap("Sneha Iyer")
        compose.tapLabel("Close")
        compose.onNodeWithContentDescription("Pick who can reach you: done").assertExists()
        compose.tap("Done")
        assertTrue(graph.repository.settings.value.setupDone)
        compose.onNodeWithText("1 chat can reach you").assertIsDisplayed()
    }

    @Test fun `going on with nobody is asked for before Done appears`() {
        val graph = steps(FakeGraph())
        compose.tap("Skip for now")
        assertFalse(graph.repository.settings.value.setupDone)
        compose.tap("Done")
        assertTrue(graph.repository.settings.value.setupDone)
    }

    @Test fun `typing someone in from setup comes back to setup`() {
        steps(FakeGraph())
        compose.tap("Add someone", scroll = true)
        compose.tap("Type it in")
        compose.field("Name").assertExists()
        compose.tapLabel("Back")
        compose.onNodeWithText("Pick who can reach you").assertExists()
    }

    @Test fun `a phone with no page for one app gets the list`() {
        steps(Demo.graph().apply { access.current = none })
        val app = shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
        val list = ComponentName("com.android.settings", "com.android.settings.Listeners")
        val packages = shadowOf(compose.activity.packageManager)
        packages.addActivityIfNotPresent(list)
        packages.addIntentFilterForActivity(
            list,
            IntentFilter(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply { addCategory(Intent.CATEGORY_DEFAULT) },
        )
        app.checkActivities(true)
        compose.tap("Allow access")
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, app.nextStartedActivity.action)
    }

    private fun accessIntent() = AndroidSystemAccess(ApplicationProvider.getApplicationContext()).notificationAccessIntent()

    @Test fun `Android 11 and newer open our own listener switch`() {
        val intent = accessIntent()
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, intent.action)
        assertEquals(
            ComponentName(ApplicationProvider.getApplicationContext<android.app.Application>(), GuardListenerService::class.java).flattenToString(),
            intent.getStringExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME),
        )
    }

    @Config(sdk = [29])
    @Test fun `older phones open the list`() {
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, accessIntent().action)
    }
}
