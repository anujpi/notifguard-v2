package com.anuj.notifguard

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.SeenSender
import com.anuj.notifguard.ui.NotifGuardApp
import com.anuj.notifguard.ui.theme.GuardTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The phone's contacts, as far as the one row the picker hands back. */
class OneContact : ContentProvider() {
    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor =
        MatrixCursor(arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER)).apply { addRow(arrayOf(name, number)) }
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0

    companion object {
        var name = ""
        var number = ""
    }
}

/** Adding someone from Home. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class AddSheetTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun count(text: String) = compose.onAllNodesWithText(text, substring = true, ignoreCase = true).fetchSemanticsNodes().size

    private fun add() = compose.tapLabel("Add someone", scroll = true)

    private fun pickFromBook(name: String, number: String) {
        OneContact.name = name
        OneContact.number = number
        Robolectric.buildContentProvider(OneContact::class.java).create("com.android.contacts")
        compose.tap("From your contacts")
        val shadow = shadowOf(compose.activity)
        val asked = shadow.nextStartedActivityForResult.intent
        assertEquals(Intent.ACTION_PICK, asked.action)
        assertEquals(Phone.CONTENT_URI, asked.data)
        compose.runOnUiThread {
            shadow.receiveResult(asked, Activity.RESULT_OK, Intent().setData(Uri.parse("content://com.android.contacts/data/7")))
        }
        compose.waitForIdle()
    }

    @Test fun `a tap on a recent chat plugs them in, and Undo takes them out`() {
        val graph = Demo.graph()
        compose.launch(graph)
        add()
        compose.tap("Sneha Iyer")
        val saved = graph.repository.contacts.value.single { it.name == "Sneha Iyer" }
        assertEquals(Tier.PICKED, saved.tier)
        assertEquals(ContactKind.PERSON, saved.kind)
        assertEquals(graph.repository.seen.value[1].handles, saved.handles)
        compose.onNodeWithText("Sneha Iyer can reach you").assertIsDisplayed()
        compose.tap("Undo")
        assertEquals(4, graph.repository.contacts.value.size)
        compose.onNodeWithText("Sneha Iyer can reach you").assertDoesNotExist()
    }

    @Test fun `a group is plugged in as a group`() {
        val graph = Demo.graph()
        compose.launch(graph)
        add()
        compose.tap("Hostel B Wing", scroll = true)
        assertEquals(ContactKind.GROUP, graph.repository.contacts.value.single { it.name == "Hostel B Wing" }.kind)
    }

    @Test fun `a chat of someone picked opens them, and makes no second one`() {
        val graph = Demo.graph()
        compose.launch(graph)
        add()
        compose.tap("Rahul Sharma")
        compose.field("Name").assertExists()
        compose.onNodeWithText("Chats that reach you as Rahul").assertExists()
        assertEquals(4, graph.repository.contacts.value.size)
    }

    @Test fun `private people are never in the sheet`() {
        val graph = Demo.graph()
        graph.repository.seen.value += SeenSender(9, "com.whatsapp", Demo.PRIVATE_NAME, false, Demo.private.handles, System.currentTimeMillis())
        compose.launch(graph)
        add()
        assertEquals(0, count("Priya"))
        compose.onNodeWithText("Someone private").assertIsDisplayed()
    }

    @Test fun `someone from the contacts is known by number and name`() {
        val graph = Demo.graph()
        compose.launch(graph)
        add()
        pickFromBook("Dev Rao", "+91 90000 11111")
        val saved = graph.repository.contacts.value.single { it.name == "Dev Rao" }
        assertEquals(Tier.PICKED, saved.tier)
        assertEquals(listOf(Handle(null, HandleType.PHONE, "+91 90000 11111"), Handle(null, HandleType.NAME, "Dev Rao")), saved.handles)
        compose.onNodeWithText("Dev Rao can reach you").assertIsDisplayed()
    }

    @Test fun `a contact who is picked already is opened`() {
        val graph = Demo.graph()
        compose.launch(graph)
        add()
        pickFromBook("Raahi", "098123 45210")
        compose.onNodeWithText("Chats that reach you as Rahul").assertExists()
        assertEquals(4, graph.repository.contacts.value.size)
    }

    @Test fun `a contact who is private shows nothing, and is known by no more than they are`() {
        val graph = Demo.graph()
        compose.launch(graph)
        add()
        pickFromBook(Demo.PRIVATE_NAME, "+91 90000 22222")
        val saved = graph.repository.contacts.value.single { it.tier == Tier.PICKED && it.name == Demo.PRIVATE_NAME }
        // Their number would have outranked the private person's name.
        assertEquals(listOf(Handle(null, HandleType.NAME, Demo.PRIVATE_NAME)), saved.handles)
        compose.onNodeWithText("${Demo.PRIVATE_NAME} can reach you").assertIsDisplayed()
        assertEquals(0, count("Private messages"))
    }

    @Test fun `typing it in opens an empty page with no warning until he does something`() {
        compose.launch(Demo.graph())
        add()
        compose.tap("Type it in")
        compose.onNodeWithText("Link a recent chat").assertExists()
        compose.onNodeWithText("The guard can't tell it's them yet").assertDoesNotExist()
        compose.field("Name").performTextInput("Dev")
        compose.onNodeWithText("The guard can't tell it's them yet").assertExists()
    }

    @Test fun `someone private starts private, and leaving at once asks nothing`() {
        compose.launch(Demo.graph())
        add()
        compose.tap("Someone private")
        compose.onNodeWithText("Private").assertIsSelected()
        compose.onNodeWithText("The guard can't tell it's them yet").assertDoesNotExist()
        compose.tapLabel("Back")
        compose.onNodeWithContentDescription("Guard").assertIsDisplayed()
    }

    private fun savePrivate(name: String) {
        add()
        compose.tap("Someone private")
        compose.field("Name").performTextInput(name)
        compose.tap("Type it in", scroll = true)
        compose.onNodeWithContentDescription("Name exactly as the app shows it").performTextInput(name)
        compose.tap("Add")
        compose.tap("Save")
    }

    @Test fun `the first private person brings up what the other apps must hide`() {
        val graph = Demo.graph(privateContact = false)
        compose.launch(graph)
        savePrivate("Zoya")
        compose.onNodeWithText("Hide the originals").assertIsDisplayed()
        compose.onNodeWithText("turn off Pop-up", substring = true).assertExists()
        compose.tapLabel("Close")
        compose.onNodeWithContentDescription("Guard").assertIsDisplayed()
        savePrivate("Meera")
        compose.onNodeWithText("Hide the originals").assertDoesNotExist()
        compose.onNodeWithContentDescription("Guard").assertIsDisplayed()
    }

    @Test fun `turning the phone over that sheet does not offer to save them again`() {
        val graph = Demo.graph(privateContact = false)
        val restore = StateRestorationTester(compose)
        restore.setContent { GuardTheme { NotifGuardApp(graph, FakeVault()) { _, _, _, _ -> } } }
        compose.waitForIdle()
        savePrivate("Zoya")
        restore.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.onNodeWithText("Hide the originals").assertExists()
        compose.tapLabel("Close")
        compose.onNodeWithContentDescription("Guard").assertExists()
        assertEquals(1, graph.repository.contacts.value.count { it.tier == Tier.PRIVATE })
    }

    @Test fun `hiding the originals can be read again from Settings`() {
        compose.launch(Demo.graph())
        compose.tapLabel("Settings tab")
        compose.tap("Run setup again", scroll = true)
        compose.tap("Hide the originals", scroll = true)
        compose.onNodeWithText("turn off Pop-up", substring = true).assertIsDisplayed()
        assertEquals(1, compose.onAllNodesWithContentDescription("Close").fetchSemanticsNodes().size)
    }

    @Test fun pictures() {
        compose.launch(Demo.graph())
        add()
        compose.shot("add-1-sheet")
        compose.tap("Sneha Iyer")
        compose.shot("add-2-added")
    }
}
