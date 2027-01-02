package com.anuj.notifguard

import android.graphics.Bitmap
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.data.Backup
import com.anuj.notifguard.data.BackupFormat
import com.anuj.notifguard.ui.screens.BackupFile
import com.anuj.notifguard.ui.screens.BackupPicker
import com.anuj.notifguard.ui.screens.BackupPicking
import com.anuj.notifguard.ui.screens.BackupScreen
import com.anuj.notifguard.ui.screens.BackupStep
import com.anuj.notifguard.ui.components.Camera
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.theme.GuardTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The way through the three pages of saving and bringing back, and what they look like. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class BackupFlowTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private class Disk : BackupFile {
        var bytes: ByteArray? = null
        override fun read() = bytes!!
        override fun write(bytes: ByteArray) {
            this.bytes = bytes
        }
    }

    private val disk = Disk()
    private val password = "correct horse"

    /** The newest page's ears, as the system's picker hands its answer to whoever is there by then. */
    private var answer: () -> Unit = {}
    private var asked = 0
    private var left = 0

    private val held: BackupPicking = { made, chosen ->
        SideEffect { answer = { made(disk) } }
        object : BackupPicker {
            override fun create(name: String) {
                asked++
            }
            override fun open() = chosen(disk)
        }
    }

    private fun page(graph: FakeGraph, start: BackupStep = BackupStep.CHOOSE): @Composable () -> Unit =
        { BackupScreen(graph, FakeVault(succeeds = true), { left++ }, held, start) }

    private fun says(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun await(text: String) = compose.waitUntil(10_000) { says(text) }

    private fun type(field: String, text: String) {
        compose.field(field).performScrollTo().performTextInput(text)
        compose.waitForIdle()
    }

    private fun back() = compose.tapLabel("Back")

    private fun filed() = BackupFormat.seal(Backup(listOf(Demo.rahul, Demo.aman, Demo.college), GuardSettings()), password.toCharArray())

    private fun pixels(): Bitmap {
        compose.waitForIdle()
        return (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view.saveScreenshot("backup-same")
    }

    @Test fun `the choice leads to each step and back again`() {
        compose.show(width = 411f, content = page(Demo.graph()))
        compose.tap("Save them", scroll = true)
        assert(says("Type a password"))
        assert(!says("Messages are not in it."))
        back()
        compose.tap("Bring them back", scroll = true)
        assert(says("Choose a file"))
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assert(says("Messages are not in it."))
        assertEquals(0, left)
        back()
        assertEquals(1, left)
    }

    @Test fun `a page opened on a step is left from it`() {
        compose.show(width = 411f, content = page(FakeGraph(), BackupStep.BRING))
        back()
        assertEquals(1, left)
    }

    @Test fun `with nobody saved, only bringing back is offered`() {
        compose.show(width = 411f, content = page(FakeGraph()))
        compose.tap("Nobody to save yet", scroll = true)
        assert(says("Messages are not in it."))
    }

    @Test fun `a turn while the picker is up still writes the file, and no password is in saved state`() {
        var registry = SaveableStateRegistry(null) { true }
        var up by mutableStateOf(true)
        val content = page(Demo.graph(privateContact = false))
        compose.show(width = 411f) {
            if (up) CompositionLocalProvider(LocalSaveableStateRegistry provides registry) { content() }
        }
        compose.tap("Save them", scroll = true)
        type("Password", password)
        type("Password again", password)
        assert(!registry.performSave().toString().contains(password))
        compose.tap("Save to a file", scroll = true)
        // Emptied just before the picker is asked.
        await("Type a password")
        assertEquals(1, asked)
        val saved = registry.performSave()
        assert(!saved.toString().contains(password))
        compose.runOnIdle { up = false }
        compose.runOnIdle {
            registry = SaveableStateRegistry(saved) { true }
            up = true
        }
        compose.waitForIdle()
        compose.runOnIdle { answer() }
        await("Saved. Keep the password safe.")
        assertTrue(disk.bytes != null)
        compose.tap("Done", scroll = true)
        assertEquals(1, left)
    }

    @Test fun `what is typed is still there after the page is rebuilt`() {
        val restoring = StateRestorationTester(compose)
        val content = page(Demo.graph(privateContact = false))
        restoring.setContent { GuardTheme(content) }
        compose.tap("Save them", scroll = true)
        type("Password", password)
        type("Password again", password)
        restoring.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Save to a file").performScrollTo()
    }

    @Test fun `the question asks how many`() {
        disk.bytes = filed()
        compose.show(width = 411f, content = page(FakeGraph(), BackupStep.BRING))
        compose.tap("Choose a file", scroll = true)
        await("Type its password")
        type("Password for the file", password)
        compose.tap("Open the file", scroll = true)
        await("Bring back 3 people and groups?")
    }

    @Test fun `Welcome leads to bringing back and back again, with screenshots blocked there`() {
        val graph = Demo.graph()
        graph.repository.settings.value = GuardSettings()
        compose.launch(graph)
        compose.tap("Bring back from a file", scroll = true)
        assert(says("Choose a file"))
        assertNotEquals(0, compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
        back()
        assert(says("Set it up"))
        assertEquals(0, compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
    }

    @Test fun `the case looks the same for one person and for six`() {
        var graph by mutableStateOf(Demo.graph(privateContact = false).apply { repository.contacts.value = listOf(Demo.aman) })
        compose.show(width = 411f) { key(graph) { page(graph)() } }
        val one = pixels()
        compose.runOnIdle { graph = Demo.full() }
        assertTrue(one.sameAs(pixels()))
    }

    /** Every state of the three pages, as he would see them. */
    private fun renders(scale: Float, suffix: String) {
        var graph by mutableStateOf(Demo.graph(privateContact = false))
        var start by mutableStateOf(BackupStep.CHOOSE)
        var page by mutableStateOf(0)
        compose.show(scale, 411f) { key(page) { BackupScreen(graph, FakeVault(succeeds = true), {}, held, start) } }
        fun open(at: BackupStep, people: FakeGraph) {
            compose.runOnIdle { graph = people; start = at; page++ }
            compose.waitForIdle()
        }
        compose.shot("backup-choice$suffix")

        open(BackupStep.CHOOSE, FakeGraph())
        compose.shot("backup-choice-empty$suffix")

        open(BackupStep.SAVE, Demo.graph(privateContact = false))
        compose.shot("backup-save$suffix")
        type("Password", password)
        type("Password again", "something else")
        compose.onNodeWithText("The passwords don't match").performScrollTo()
        compose.shot("backup-mismatch$suffix")
        open(BackupStep.SAVE, Demo.graph(privateContact = false))
        type("Password", password)
        type("Password again", password)
        compose.tap("Save to a file", scroll = true)
        await("Type a password")
        compose.runOnIdle { answer() }
        await("Saved. Keep the password safe.")
        compose.onNodeWithText("Done").performScrollTo()
        compose.shot("backup-saved$suffix")

        disk.bytes = filed()
        open(BackupStep.BRING, FakeGraph())
        compose.shot("backup-bring$suffix")
        compose.tap("Choose a file", scroll = true)
        await("Type its password")
        compose.onNodeWithText("Type its password").performScrollTo()
        compose.shot("backup-bring-password$suffix")
        type("Password for the file", "wrong horse")
        compose.tap("Open the file", scroll = true)
        await(BackupFormat.WRONG)
        compose.onNodeWithText(BackupFormat.WRONG).performScrollTo()
        compose.shot("backup-wrong$suffix")
        compose.tap("Choose a file", scroll = true)
        await("Type its password")
        type("Password for the file", password)
        compose.tap("Open the file", scroll = true)
        await("Yes, bring them back")
        compose.shot("backup-question$suffix")
        compose.tap("Yes, bring them back")
        await("Brought back 3 people and groups.")
        compose.onNodeWithText("Done").performScrollTo()
        compose.shot("backup-brought$suffix")
    }

    @Test fun shots() = renders(1f, "")

    @Test fun shotsLarge() = renders(1.5f, "-large")

    @Test @Config(qualifiers = "w891dp-h411dp-land-420dpi") fun shotLandscape() {
        compose.show(width = 891f, content = page(Demo.graph()))
        compose.shot("backup-land")
    }

    /** With animations on and the clock held, half way through shutting. */
    @Test fun shotLid() {
        compose.setContent {
            GuardTheme {
                CompositionLocalProvider(LocalCamera provides Camera(205.5.dp, 17.dp, true)) { page(Demo.graph(privateContact = false), BackupStep.SAVE)() }
            }
        }
        compose.applyInsets()
        type("Password", password)
        type("Password again", password)
        compose.tap("Save to a file", scroll = true)
        await("Type a password")
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { answer() }
        while (!says("Saved. Keep")) {
            Thread.sleep(5)
            compose.mainClock.advanceTimeByFrame()
        }
        compose.mainClock.advanceTimeBy(210)
        compose.shot("backup-lid")
    }
}
