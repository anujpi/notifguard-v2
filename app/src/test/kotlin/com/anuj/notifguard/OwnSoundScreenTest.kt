package com.anuj.notifguard

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.anuj.notifguard.core.PingSound
import com.anuj.notifguard.ui.screens.soundClash
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
@Config(qualifiers = "w360dp-h780dp-xxhdpi")
class OwnSoundScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val graph = Demo.graph()
    private fun saved(name: String) = graph.repository.contacts.value.single { it.name == name }

    private fun openRahul() {
        compose.tapLabel("Edit Rahul", scroll = true)
        compose.tap("When they write", scroll = true)
    }

    private fun openPrivate() {
        compose.tapLabel("Open private messages", scroll = true)
        compose.tap("Edit")
        compose.tap("When they write", scroll = true)
    }

    @Test fun `a private person is silent until a sound is chosen, which is played and saved`() {
        compose.launch(graph, FakeVault(succeeds = true))
        openPrivate()
        compose.onNodeWithText("Silent").assertIsSelected()
        compose.onNodeWithText("Others near you hear it too.").assertDoesNotExist()
        compose.tap("Marimba", scroll = true)
        compose.onNodeWithText("Others near you hear it too.").assertExists()
        assertEquals(PingSound.MARIMBA, graph.pinged.last().heardSound)
        compose.tapLabel("Save")
        assertTrue(saved(Demo.PRIVATE_NAME).privateSound)
        assertEquals(PingSound.MARIMBA, saved(Demo.PRIVATE_NAME).sound)
    }

    @Test fun `it says why a sound can't be heard now`() {
        graph.quietWhy = "the phone is on vibrate"
        compose.launch(graph)
        openRahul()
        compose.tap("Chime", scroll = true)
        compose.onNodeWithText("You won't hear it now: the phone is on vibrate.").assertExists()
        compose.tap("Silent", scroll = true)
        compose.onNodeWithText("You won't hear it now", substring = true).assertDoesNotExist()
    }

    @Test fun `a picked person made private starts silent`() {
        compose.launch(graph, FakeVault(succeeds = true))
        openRahul()
        compose.tap("Chime", scroll = true)
        compose.tap("Private", scroll = true)
        compose.onNodeWithText("Silent").assertIsSelected()
        compose.tapLabel("Save")
        assertFalse(saved("Rahul").privateSound)
    }

    @Test fun `a picked person's page never says a private person has the sound`() {
        runBlockingSave { it.saveContact(saved(Demo.PRIVATE_NAME).chose(PingSound.CHIME)) }
        compose.launch(graph)
        openRahul()
        compose.tap("Chime", scroll = true)
        compose.onNodeWithText("${Demo.PRIVATE_NAME} has this one too").assertDoesNotExist()
        compose.onNodeWithText("has this one too", substring = true).assertDoesNotExist()
    }

    @Test fun `the private page says who else has the sound`() {
        runBlockingSave { it.saveContact(saved("Rahul").chose(PingSound.DROP)) }
        compose.launch(graph, FakeVault(succeeds = true))
        openPrivate()
        compose.tap("Drop", scroll = true)
        compose.onNodeWithText("Rahul has this one too").performScrollTo().assertExists()
    }

    @Test fun `private namesakes are only named where asked for`() {
        val private = saved(Demo.PRIVATE_NAME).chose(PingSound.BELL)
        val rahul = saved("Rahul").chose(PingSound.BELL)
        assertNull(soundClash(rahul, listOf(private), namePrivate = false))
        assertEquals("${Demo.PRIVATE_NAME} has this one too", soundClash(rahul, listOf(private), namePrivate = true))
        assertNull(soundClash(rahul.chose(PingSound.NONE), listOf(saved("Aman").chose(PingSound.NONE)), false))
    }

    @Test fun `one of the phone's sounds is picked with the system's own picker`() {
        val uri = Uri.parse("content://media/internal/audio/media/7")
        org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(
            org.robolectric.shadows.util.DataSource.toDataSource(compose.activity, uri),
            org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(500, 0),
        )
        compose.launch(graph)
        openRahul()
        compose.tap("From your phone", scroll = true)
        val asked = shadowOf(compose.activity).nextStartedActivityForResult
        assertEquals(RingtoneManager.ACTION_RINGTONE_PICKER, asked.intent.action)
        assertEquals(RingtoneManager.TYPE_NOTIFICATION, asked.intent.getIntExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, 0))
        shadowOf(compose.activity).receiveResult(asked.intent, Activity.RESULT_OK, Intent().putExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, uri))
        compose.waitUntil(5_000) { graph.pinged.lastOrNull()?.sound == PingSound.PHONE }
        assertEquals(uri.toString(), graph.pinged.last().soundRef)
    }

    private fun pickFile(bytes: Int) {
        val uri = Uri.parse("content://files/song")
        shadowOf(compose.activity.contentResolver).registerInputStream(uri, java.io.ByteArrayInputStream(ByteArray(bytes)))
        compose.tap("A sound file", scroll = true)
        val asked = shadowOf(compose.activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, asked.intent.action)
        shadowOf(compose.activity).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(uri))
    }

    private fun copies() = java.io.File(compose.activity.filesDir, "sounds").list().orEmpty().toList()

    @Test fun `a sound file is copied, and the copy goes if he discards`() {
        org.robolectric.shadows.ShadowMediaPlayer.setMediaInfoProvider { org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(500, 0) }
        compose.launch(graph)
        openRahul()
        pickFile(100)
        compose.waitUntil(5_000) { graph.pinged.lastOrNull()?.sound == PingSound.FILE }
        assertEquals(listOf(graph.pinged.last().soundRef), copies())
        compose.tapLabel("Back")
        compose.tap("Discard")
        compose.waitUntil(5_000) { copies().isEmpty() }
    }

    @Test fun `a file that is too big is said so and not kept`() {
        compose.launch(graph)
        openRahul()
        pickFile(com.anuj.notifguard.service.SoundFiles.MAX_BYTES.toInt() + 1)
        val said = "That file is too big. Pick one under 5 MB."
        compose.waitUntil(5_000) { compose.onAllNodesWithText(said).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(copies().isEmpty())
    }

    @Test fun `a file that can't be played is said so and not kept`() {
        compose.launch(graph)
        openRahul()
        pickFile(100)
        val said = "That sound can't be played. Try another one."
        compose.waitUntil(5_000) { compose.onAllNodesWithText(said).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(copies().isEmpty())
    }

    @Test fun `every choice fits with large text`() {
        compose.launch(graph, fontScale = 2f)
        openRahul()
        listOf("Phone", "Soft", "Bell", "Drop", "Knock", "Chime", "Marimba", "Rise", "Fall", "Pluck", "Blip", "Silent", "From your phone", "A sound file")
            .forEach { compose.onNodeWithText(it).performScrollTo().assertExists() }
        compose.onNodeWithText("Marimba").performScrollTo()
        compose.shot("sounds-large")
    }

    @Test fun `the choices as they look`() {
        compose.launch(graph, FakeVault(succeeds = true))
        openPrivate()
        compose.tap("Chime", scroll = true)
        compose.onNodeWithContentDescription("Save").assertExists()
        compose.onNodeWithText("Others near you hear it too.").performScrollTo()
        compose.shot("sounds-private")
    }

    private fun runBlockingSave(block: suspend (com.anuj.notifguard.data.GuardRepository) -> Unit) =
        kotlinx.coroutines.runBlocking { block(graph.repository) }
}
