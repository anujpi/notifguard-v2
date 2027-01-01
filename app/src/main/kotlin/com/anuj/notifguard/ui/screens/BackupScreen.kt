package com.anuj.notifguard.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.BackupFormat
import com.anuj.notifguard.data.BadBackup
import com.anuj.notifguard.data.Backup
import com.anuj.notifguard.data.backup
import com.anuj.notifguard.data.bringBack
import com.anuj.notifguard.data.readBackup
import com.anuj.notifguard.ui.VaultLock
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Sheet
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.Unlearned
import com.anuj.notifguard.ui.components.labelled
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.PlateShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A file he picked. Both may take a while and may throw. */
interface BackupFile {
    fun read(): ByteArray
    fun write(bytes: ByteArray)
}

/** The system's file picker. */
interface BackupPicker {
    fun create(name: String)
    fun open()
}

/** Makes a picker that hands over the file he made or chose. A test stands in here. */
typealias BackupPicking = @Composable (made: (BackupFile) -> Unit, chosen: (BackupFile) -> Unit) -> BackupPicker

private class SystemFile(private val context: Context, private val uri: Uri) : BackupFile {
    override fun read() = context.contentResolver.openInputStream(uri)!!.use { it.readBackup() }

    override fun write(bytes: ByteArray) {
        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) }
    }
}

@Composable
private fun systemPicker(made: (BackupFile) -> Unit, chosen: (BackupFile) -> Unit): BackupPicker {
    val context = LocalContext.current.applicationContext
    val onMade by rememberUpdatedState(made)
    val onChosen by rememberUpdatedState(chosen)
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) onMade(SystemFile(context, uri))
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onChosen(SystemFile(context, uri))
    }
    return object : BackupPicker {
        override fun create(name: String) = create.launch(name)
        override fun open() = open.launch(arrayOf("*/*"))
    }
}

private const val FILE_NAME = "notifguard-people.ngbackup"
private const val NOT_SAVED = "Couldn't save the file. If one was made, delete it and try again."
private const val NO_PICKER = "This phone has no app for picking files."

private fun counted(n: Int) = if (n == 1) "1 person or group" else "$n people and groups"

@Composable
fun BackupScreen(
    graph: AppGraph,
    vault: VaultLock,
    back: () -> Unit,
    picking: BackupPicking = { made, chosen -> systemPicker(made, chosen) },
) {
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val unlocked by vault.unlocked.collectAsState()
    val scope = rememberCoroutineScope()
    // None of this is saveable: a password or what a file holds must not be written to disk by the system.
    var first by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var filePassword by remember { mutableStateOf("") }
    var sealed by remember { mutableStateOf<ByteArray?>(null) }
    var chosen by remember { mutableStateOf<ByteArray?>(null) }
    var found by remember { mutableStateOf<Backup?>(null) }
    // Kept while the question slides away.
    var total by remember { mutableStateOf(0) }
    var saveSaid by remember { mutableStateOf<String?>(null) }
    var openSaid by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf<(() -> Unit)?>(null) }

    /** With anyone private here, only once the phone's owner has proved it is them. */
    fun behindLock(say: (String) -> Unit, action: () -> Unit) {
        val open = vault.unlocked.value || graph.repository.contacts.value.none { it.tier == Tier.PRIVATE }
        when {
            open -> action()
            !vault.available() -> say("Set a screen lock on this phone first.")
            else -> {
                waiting = action
                vault.unlock { waiting = null; say(it) }
            }
        }
    }
    LaunchedEffect(unlocked) {
        if (unlocked) waiting?.let { waiting = null; it() }
    }

    val picker = picking(
        { file ->
            val bytes = sealed
            sealed = null
            if (bytes == null) saveSaid = NOT_SAVED
            else {
                busy = true
                scope.launch {
                    saveSaid = withContext(Dispatchers.IO + NonCancellable) { saved(file, bytes) }
                    busy = false
                }
            }
        },
        { file ->
            busy = true
            chosen = null
            filePassword = ""
            openSaid = null
            scope.launch {
                try {
                    chosen = withContext(Dispatchers.IO) { file.read() }
                } catch (e: Exception) {
                    openSaid = (e as? BadBackup)?.message ?: "Couldn't read that file."
                }
                busy = false
            }
        },
    )

    fun save() = behindLock({ saveSaid = it }) {
        val password = first.toCharArray()
        busy = true
        saveSaid = null
        scope.launch {
            try {
                val all = graph.repository.backup()
                sealed = withContext(Dispatchers.Default) { BackupFormat.seal(all, password) }
                first = ""
                again = ""
                runCatching { picker.create(FILE_NAME) }.onFailure { saveSaid = NO_PICKER }
            } catch (e: Exception) {
                saveSaid = NOT_SAVED
            } finally {
                password.fill('\u0000')
                busy = false
            }
        }
    }

    fun openFile() {
        val bytes = chosen ?: return
        val password = filePassword.toCharArray()
        busy = true
        openSaid = null
        scope.launch {
            try {
                found = withContext(Dispatchers.Default) { BackupFormat.open(bytes, password) }.also { total = it.contacts.size }
                filePassword = ""
            } catch (e: BadBackup) {
                openSaid = e.message
            } finally {
                password.fill('\u0000')
                busy = false
            }
        }
    }

    fun apply() {
        val all = found ?: return
        // The question stays up until the lock is passed, so a cancelled prompt loses nothing.
        behindLock({ openSaid = it; found = null }) {
            found = null
            busy = true
            scope.launch {
                openSaid = try {
                    graph.repository.bringBack(all)
                    chosen = null
                    "Brought back ${counted(all.contacts.size)}."
                } catch (e: Exception) {
                    "Couldn't bring all of them back. Try the file again."
                }
                busy = false
            }
        }
    }

    Box(Modifier.fillMaxSize().background(LocalBoard.current.ground)) {
        Column(Modifier.fillMaxSize()) {
            TopBar(back)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(bottom = 20.dp)) {
                ScreenTitle("Save and bring back")
                Note(
                    "The file holds the people and groups you picked, their colours and sounds, and your settings. " +
                        "Messages are not in it. They stay on this phone.",
                    Modifier.padding(start = Side, end = Side, top = 8.dp),
                )

                Heading("Save", Modifier.padding(start = Side, end = Side, top = 32.dp, bottom = 8.dp))
                Secret(first, { first = it }, "Password")
                Secret(again, { again = it }, "Password again")
                Note("8 characters or more. Without it the file can't be opened.", Modifier.padding(start = Side, end = Side, top = 4.dp))
                val missing = when {
                    busy -> "Working…"
                    contacts.isEmpty() -> "Nobody to save yet"
                    first.isEmpty() -> "Type a password"
                    first.length < BackupFormat.MIN_PASSWORD -> "8 characters or more"
                    again.isEmpty() -> "Type it again"
                    first != again -> "The passwords don't match"
                    else -> null
                }
                PlateButton(missing ?: "Save to a file", Modifier.fillMaxWidth().padding(horizontal = Side).padding(top = 12.dp), enabled = missing == null, onClick = ::save)
                Said(saveSaid)

                Heading("Bring them back", Modifier.padding(start = Side, end = Side, top = 32.dp, bottom = 8.dp))
                PlateButton("Choose a file", Modifier.fillMaxWidth().padding(horizontal = Side), ButtonTone.FLAT, enabled = !busy) {
                    openSaid = null
                    runCatching { picker.open() }.onFailure { openSaid = NO_PICKER }
                }
                if (chosen != null) {
                    Secret(filePassword, { filePassword = it }, "Password for the file")
                    val wanted = if (busy) "Working…" else if (filePassword.isEmpty()) "Type its password" else null
                    PlateButton(wanted ?: "Open the file", Modifier.fillMaxWidth().padding(horizontal = Side).padding(top = 12.dp), ButtonTone.FLAT, enabled = wanted == null, onClick = ::openFile)
                }
                Said(openSaid)
            }
        }
        Sheet(found != null, counted(total), { found = null }) {
            Note(
                "Anyone already here with the same name and chats is replaced. Everyone else stays. Your settings become the file's.",
                Modifier.padding(horizontal = Side, vertical = 8.dp),
            )
            PlateButton("Yes, bring them back", Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 8.dp), onClick = ::apply)
        }
    }
}

/** Writes and reads back, so that "saved" is only said of a file that holds it all. */
private fun saved(file: BackupFile, bytes: ByteArray): String {
    if (runCatching { file.write(bytes) }.isFailure) return NOT_SAVED
    val back = runCatching { file.read() }.getOrNull()
        ?: return "Saved, but it couldn't be read back to check."
    // No number: set against the people on Home it would say how many are private.
    return if (back.contentEquals(bytes)) "Saved. Keep the password safe." else NOT_SAVED
}

@Composable
private fun Said(text: String?) {
    if (text != null) Note(text, Modifier.padding(start = Side, end = Side, top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, LocalBoard.current.ink)
}

/** A [com.anuj.notifguard.ui.components.Field] that shows dots. */
@Composable
private fun Secret(value: String, onChange: (String) -> Unit, label: String) {
    val board = LocalBoard.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Unlearned {
        BasicTextField(
            value,
            onChange,
            Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 4.dp).labelled(label, value).semantics { password() },
            singleLine = true,
            interactionSource = source,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = board.ink),
            cursorBrush = SolidColor(board.ink),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            decorationBox = { inner ->
                Box(
                    Modifier.background(board.low, PlateShape).border(2.dp, if (focused) board.ink else board.line, PlateShape)
                        .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) Text(label, style = MaterialTheme.typography.bodyLarge, color = board.sub)
                    inner()
                }
            },
        )
    }
}
