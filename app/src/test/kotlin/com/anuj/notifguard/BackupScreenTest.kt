package com.anuj.notifguard

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import com.anuj.notifguard.data.Backup
import com.anuj.notifguard.data.BackupFormat
import com.anuj.notifguard.ui.screens.BackupFile
import com.anuj.notifguard.ui.screens.BackupPicker
import com.anuj.notifguard.ui.screens.BackupPicking
import com.anuj.notifguard.ui.screens.BackupScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Saving people to a file and bringing them back, with the file and its picker stood in for. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class BackupScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private class Disk : BackupFile {
        var bytes: ByteArray? = null
        var full = false
        var made = 0
        override fun read() = bytes!!
        override fun write(bytes: ByteArray) {
            if (full) error("no room")
            this.bytes = bytes
        }
    }

    private val disk = Disk()
    private val password = "correct horse"

    /** The picker covers the app, which locks the vault as it does on a phone. */
    private fun picking(vault: FakeVault): BackupPicking = { made, chosen ->
        object : BackupPicker {
            override fun create(name: String) {
                vault.lock()
                disk.made++
                made(disk)
            }
            override fun open() {
                vault.lock()
                chosen(disk)
            }
        }
    }

    private fun show(graph: FakeGraph, vault: FakeVault = FakeVault()) = compose.show { BackupScreen(graph, vault, {}, picking(vault)) }

    private fun says(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun await(text: String) {
        compose.waitUntil(10_000) { says(text) }
    }

    private fun type(field: String, text: String) {
        compose.field(field).performScrollTo().performTextInput(text)
        compose.waitForIdle()
    }

    private fun save() {
        compose.tap("Save them", scroll = true)
        type("Password", password)
        type("Password again", password)
        compose.tap("Save to a file", scroll = true)
    }

    @Test fun `saved people come back on an empty phone`() {
        val old = Demo.graph(privateContact = false)
        val graph = FakeGraph()
        var current by mutableStateOf(old)
        compose.show { key(current) { BackupScreen(current, FakeVault(), {}, picking(FakeVault())) } }
        save()
        await("Saved. Keep the password safe.")
        compose.runOnIdle { current = graph }
        compose.waitForIdle()
        compose.tap("Bring them back", scroll = true)
        compose.tap("Choose a file", scroll = true)
        await("Type its password")
        type("Password for the file", password)
        compose.tap("Open the file", scroll = true)
        await("Yes, bring them back")
        assertEquals(0, graph.repository.contacts.value.size)
        compose.tap("Yes, bring them back")
        await("Brought back 3 people and groups.")
        assertEquals(old.repository.contacts.value.map { it.name }.toSet(), graph.repository.contacts.value.map { it.name }.toSet())
    }

    @Test fun `a password anybody would try is refused`() {
        show(Demo.graph(privateContact = false))
        compose.tap("Save them", scroll = true)
        type("Password", "12345678")
        type("Password again", "12345678")
        assert(says("Too easy to guess"))
        assert(!says("Save to a file"))
    }

    @Test fun `nothing is saved until the password is long enough and typed twice alike`() {
        show(Demo.graph(privateContact = false))
        compose.tap("Save them", scroll = true)
        type("Password", "short")
        assert(says("8 characters or more"))
        type("Password", " but longer")
        type("Password again", "something else")
        assert(says("The passwords don't match"))
        assert(!says("Save to a file"))
        assertEquals(0, disk.made)
    }

    @Test fun `a file that could not be written is not called saved`() {
        disk.full = true
        show(Demo.graph(privateContact = false))
        save()
        await("Couldn't save the file.")
        assert(!says("Saved"))
    }

    @Test fun `a wrong password changes nothing`() {
        disk.bytes = BackupFormat.seal(Backup(listOf(Demo.aman), Demo.graph().repository.settings.value), password.toCharArray())
        val graph = FakeGraph()
        show(graph)
        compose.tap("Bring them back", scroll = true)
        compose.tap("Choose a file", scroll = true)
        await("Type its password")
        type("Password for the file", "wrong horse")
        compose.tap("Open the file", scroll = true)
        await(BackupFormat.WRONG)
        assertEquals(0, graph.repository.contacts.value.size)
    }

    @Test fun `with someone private, saving waits for the lock`() {
        val vault = FakeVault(succeeds = false)
        show(Demo.graph(), vault)
        save()
        compose.waitForIdle()
        assertEquals(1, vault.prompts)
        assertEquals(0, disk.made)
        assertNull(disk.bytes)
        vault.succeeds = true
        compose.tap("Save to a file", scroll = true)
        await("Saved. Keep the password safe.")
        assertEquals(2, vault.prompts)
        assert(!says("Priya"))
    }

    @Test fun `with someone private, bringing back asks for the lock again after the picker`() {
        val graph = Demo.graph()
        disk.bytes = BackupFormat.seal(Backup(listOf(Demo.aman.copy(name = "Meera")), graph.repository.settings.value), password.toCharArray())
        val vault = FakeVault(succeeds = true)
        show(graph, vault)
        compose.tap("Bring them back", scroll = true)
        compose.tap("Choose a file", scroll = true)
        await("Type its password")
        type("Password for the file", password)
        compose.tap("Open the file", scroll = true)
        await("Yes, bring them back")
        assert(says("1 person or group"))
        compose.tap("Yes, bring them back")
        await("Brought back 1 person or group.")
        assertEquals(1, vault.prompts)
        assertEquals(5, graph.repository.contacts.value.size)
    }

    @Test fun `with someone private and no screen lock, it says to set one`() {
        show(Demo.graph(), FakeVault(hasLock = false))
        save()
        await("Set a screen lock on this phone first.")
        assertEquals(0, disk.made)
    }

    @Test fun `Settings leads to it, and screenshots are blocked there`() {
        compose.launch(Demo.graph())
        compose.tapLabel("Settings tab")
        compose.tap("Save and bring back", scroll = true)
        assert(says("Messages are not in it."))
        assertNotEquals(0, compose.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
    }

    @Test fun `a cancelled lock leaves the question up`() {
        val graph = Demo.graph()
        disk.bytes = BackupFormat.seal(Backup(listOf(Demo.aman.copy(name = "Meera")), graph.repository.settings.value), password.toCharArray())
        show(graph, FakeVault(succeeds = false))
        compose.tap("Bring them back", scroll = true)
        compose.tap("Choose a file", scroll = true)
        await("Type its password")
        type("Password for the file", password)
        compose.tap("Open the file", scroll = true)
        await("Yes, bring them back")
        compose.tap("Yes, bring them back")
        assert(says("Yes, bring them back"))
        assertEquals(4, graph.repository.contacts.value.size)
    }
}
