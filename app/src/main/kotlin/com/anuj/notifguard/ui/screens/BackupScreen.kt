package com.anuj.notifguard.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Backup
import com.anuj.notifguard.data.BackupFormat
import com.anuj.notifguard.data.BadBackup
import com.anuj.notifguard.data.backup
import com.anuj.notifguard.data.bringBack
import com.anuj.notifguard.data.readBackup
import com.anuj.notifguard.ui.VaultLock
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Field
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Sheet
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.drawPlug
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.Paint
import com.anuj.notifguard.ui.theme.Rubber
import com.anuj.notifguard.ui.theme.Steel
import com.anuj.notifguard.ui.theme.SteelDark
import com.anuj.notifguard.ui.theme.cord
import com.anuj.notifguard.ui.theme.moving
import kotlin.math.cos
import kotlin.math.sin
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

private const val FILE_NAME = "raku-people.ngbackup"
private const val SAVED = "Saved. Keep the password safe."
private const val NOT_SAVED = "Couldn't save the file. If one was made, delete it and try again."
private const val NO_PICKER = "This phone has no app for picking files."

private fun counted(n: Int) = if (n == 1) "1 person or group" else "$n people and groups"

/** Which of the three pages is up. */
enum class BackupStep { CHOOSE, SAVE, BRING }

/** What waits for the phone's lock. A name and not the action, which would be the old page's after a turn. */
private enum class Waiting { SAVE, APPLY }

/**
 * What is typed, sealed, chosen and said. It outlasts a turn of the phone and goes with the page, and is only ever
 * in memory: a password or what a file holds must not be written to disk by the system, nor logged.
 */
private class BackupDrafts : ViewModel() {
    var first by mutableStateOf("")
    var again by mutableStateOf("")
    var filePassword by mutableStateOf("")
    var sealed: ByteArray? = null
    var chosen by mutableStateOf<ByteArray?>(null)
    var found by mutableStateOf<Backup?>(null)
    // Kept while the question slides away.
    var total by mutableStateOf(0)
    var saveSaid by mutableStateOf<String?>(null)
    var openSaid by mutableStateOf<String?>(null)
    var brought by mutableStateOf(false)
    // The case: shut by a good save, opened by a good bringing back. A failure leaves both as they are.
    var savedOnce by mutableStateOf(false)
    var broughtOnce by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var waiting: Waiting? = null

    /** What the last one left on the page goes; a file already chosen stays. */
    fun startBringing() {
        if (!brought) return
        brought = false
        broughtOnce = false
        openSaid = null
    }

    override fun onCleared() {
        first = ""
        again = ""
        filePassword = ""
        sealed?.fill(0)
        chosen?.fill(0)
        sealed = null
        chosen = null
        found = null
    }
}

@Composable
fun BackupScreen(
    graph: AppGraph,
    vault: VaultLock,
    back: () -> Unit,
    picking: BackupPicking = { made, chosen -> systemPicker(made, chosen) },
    start: BackupStep = BackupStep.CHOOSE,
) {
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val unlocked by vault.unlocked.collectAsState()
    // By graph, so that what was said of one is never shown for another.
    val drafts = viewModel(key = "backup ${System.identityHashCode(graph)}") { BackupDrafts() }
    val scope = drafts.viewModelScope
    var step by rememberSaveable { mutableStateOf(start) }
    val focus = LocalFocusManager.current

    /** With anyone private here, only once the phone's owner has proved it is them. */
    fun behindLock(wants: Waiting, say: (String) -> Unit, action: () -> Unit) {
        val open = vault.unlocked.value || graph.repository.contacts.value.none { it.tier == Tier.PRIVATE }
        when {
            open -> action()
            !vault.available() -> say("Set a screen lock on this phone first.")
            else -> {
                drafts.waiting = wants
                vault.unlock { drafts.waiting = null; say(it) }
            }
        }
    }

    val picker = picking(
        { file ->
            val bytes = drafts.sealed
            drafts.sealed = null
            if (bytes == null) drafts.saveSaid = NOT_SAVED
            else {
                drafts.busy = true
                scope.launch {
                    val said = withContext(Dispatchers.IO + NonCancellable) { saved(file, bytes) }
                    drafts.saveSaid = said
                    if (said == SAVED) drafts.savedOnce = true
                    drafts.busy = false
                }
            }
        },
        { file ->
            drafts.busy = true
            drafts.chosen = null
            drafts.filePassword = ""
            drafts.openSaid = null
            drafts.brought = false
            scope.launch {
                try {
                    drafts.chosen = withContext(Dispatchers.IO) { file.read() }
                } catch (e: Exception) {
                    drafts.openSaid = (e as? BadBackup)?.message ?: "Couldn't read that file."
                }
                drafts.busy = false
            }
        },
    )

    fun save() = behindLock(Waiting.SAVE, { drafts.saveSaid = it }) {
        val password = drafts.first.toCharArray()
        // The keyboard goes, and the case is back to be seen shutting.
        focus.clearFocus()
        drafts.busy = true
        drafts.saveSaid = null
        scope.launch {
            try {
                val all = graph.repository.backup()
                drafts.sealed = withContext(Dispatchers.Default) { BackupFormat.seal(all, password) }
                drafts.first = ""
                drafts.again = ""
                runCatching { picker.create(FILE_NAME) }.onFailure { drafts.saveSaid = NO_PICKER }
            } catch (e: Exception) {
                drafts.saveSaid = NOT_SAVED
            } finally {
                password.fill('\u0000')
                drafts.busy = false
            }
        }
    }

    fun openFile() {
        val bytes = drafts.chosen ?: return
        val password = drafts.filePassword.toCharArray()
        focus.clearFocus()
        drafts.busy = true
        drafts.openSaid = null
        scope.launch {
            try {
                drafts.found = withContext(Dispatchers.Default) { BackupFormat.open(bytes, password) }.also { drafts.total = it.contacts.size }
                drafts.filePassword = ""
            } catch (e: BadBackup) {
                drafts.openSaid = e.message
            } finally {
                password.fill('\u0000')
                drafts.busy = false
            }
        }
    }

    fun apply() {
        val all = drafts.found ?: return
        // The question stays up until the lock is passed, so a cancelled prompt loses nothing.
        behindLock(Waiting.APPLY, { drafts.openSaid = it; drafts.found = null }) {
            drafts.found = null
            drafts.busy = true
            scope.launch {
                try {
                    val banks = graph.repository.bringBack(all)
                    drafts.chosen = null
                    drafts.openSaid = "Brought back ${counted(all.contacts.size - banks)}." + if (banks == 0) "" else " $banks left out: a bank or business, whose codes would be kept. Pick it again if you want that."
                    drafts.brought = true
                    drafts.broughtOnce = true
                } catch (e: Exception) {
                    drafts.openSaid = "Couldn't bring all of them back. Try the file again."
                }
                drafts.busy = false
            }
        }
    }
    LaunchedEffect(unlocked) {
        if (!unlocked) return@LaunchedEffect
        val wanted = drafts.waiting
        drafts.waiting = null
        when (wanted) {
            Waiting.SAVE -> save()
            Waiting.APPLY -> apply()
            null -> Unit
        }
    }

    val leave = { if (step == start || step == BackupStep.CHOOSE) back() else step = BackupStep.CHOOSE }
    val shut = when (step) {
        BackupStep.CHOOSE -> false
        BackupStep.SAVE -> drafts.savedOnce
        BackupStep.BRING -> !drafts.broughtOnce
    }
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val typing by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val roomForCase = LocalConfiguration.current.screenHeightDp >= 480 && !typing
    // Held here and not in the case, which is away while he types: it has to shut after it is back.
    val closing = remember(step) { Animatable(if (shut) 1f else 0f) }
    val haptic = LocalHapticFeedback.current
    val swing = moving(tween<Float>(LID_MILLIS, easing = LinearEasing))
    LaunchedEffect(closing, shut, roomForCase) {
        val to = if (shut) 1f else 0f
        if (!roomForCase || closing.value == to) return@LaunchedEffect
        closing.animateTo(to, swing)
        if (shut) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    Box(Modifier.fillMaxSize().background(LocalBoard.current.ground)) {
        Column(Modifier.fillMaxSize()) {
            TopBar(leave)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(bottom = 20.dp)) {
                val wide = Modifier.fillMaxWidth().padding(horizontal = Side)
                val secret = Modifier.padding(horizontal = Side, vertical = 4.dp)
                ScreenTitle(
                    when (step) {
                        BackupStep.CHOOSE -> "Save and bring back"
                        BackupStep.SAVE -> "Save"
                        BackupStep.BRING -> "Bring back"
                    },
                )
                if (step == BackupStep.CHOOSE) {
                    Note(
                        "The file holds the people and groups you picked, their colours and sounds, and your settings. " +
                            "Messages are not in it. They stay on this phone.",
                        Modifier.padding(start = Side, end = Side, top = 8.dp),
                    )
                }
                if (roomForCase) Case { closing.value } else Spacer(Modifier.height(20.dp))
                when (step) {
                    BackupStep.CHOOSE -> {
                        val nobody = contacts.isEmpty()
                        PlateButton(if (nobody) "Nobody to save yet" else "Save them", wide, enabled = !nobody) { drafts.savedOnce = false; drafts.saveSaid = null; step = BackupStep.SAVE }
                        PlateButton("Bring them back", wide.padding(top = 12.dp), if (nobody) ButtonTone.SOLID else ButtonTone.FLAT) { drafts.startBringing(); step = BackupStep.BRING }
                    }
                    BackupStep.SAVE -> if (drafts.saveSaid == SAVED) {
                        Said(SAVED)
                        Done(wide, back)
                    } else {
                        Field(drafts.first, { drafts.first = it }, "Password", secret, secret = true)
                        Field(drafts.again, { drafts.again = it }, "Password again", secret, secret = true)
                        Note("8 characters or more. Without it the file can't be opened.", Modifier.padding(start = Side, end = Side, top = 4.dp))
                        val missing = when {
                            drafts.busy -> "Working…"
                            contacts.isEmpty() -> "Nobody to save yet"
                            drafts.first.isEmpty() -> "Type a password"
                            drafts.first.length < BackupFormat.MIN_PASSWORD -> "8 characters or more"
                            BackupFormat.obvious(drafts.first) -> "Too easy to guess"
                            drafts.again.isEmpty() -> "Type it again"
                            drafts.first != drafts.again -> "The passwords don't match"
                            else -> null
                        }
                        PlateButton(missing ?: "Save to a file", wide.padding(top = 12.dp), enabled = missing == null, onClick = ::save)
                        Said(drafts.saveSaid)
                    }
                    BackupStep.BRING -> if (drafts.brought) {
                        Said(drafts.openSaid)
                        Done(wide, back)
                    } else {
                        PlateButton("Choose a file", wide, ButtonTone.FLAT, enabled = !drafts.busy) {
                            drafts.openSaid = null
                            runCatching { picker.open() }.onFailure { drafts.openSaid = NO_PICKER }
                        }
                        if (drafts.chosen != null) {
                            Field(drafts.filePassword, { drafts.filePassword = it }, "Password for the file", Modifier.padding(top = 8.dp).then(secret), secret = true)
                            val wanted = if (drafts.busy) "Working…" else if (drafts.filePassword.isEmpty()) "Type its password" else null
                            PlateButton(wanted ?: "Open the file", wide.padding(top = 12.dp), ButtonTone.FLAT, enabled = wanted == null, onClick = ::openFile)
                        }
                        Said(drafts.openSaid)
                    }
                }
            }
        }
        // Before the sheet, whose own back comes first while it is up.
        BackHandler(step != start && step != BackupStep.CHOOSE) { step = BackupStep.CHOOSE }
        Sheet(drafts.found != null, "Bring back ${counted(drafts.total)}?", { drafts.found = null }) {
            Note(
                "Anyone already here with the same name and chats is replaced. Everyone else stays. Your settings become the file's.",
                Modifier.padding(horizontal = Side, vertical = 8.dp),
            )
            PlateButton("Yes, bring them back", Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 8.dp), onClick = ::apply)
        }
    }
}

@Composable
private fun Done(modifier: Modifier, back: () -> Unit) =
    PlateButton("Done", modifier.padding(top = 20.dp), ButtonTone.FLAT, onClick = back)

/** Writes and reads back, so that "saved" is only said of a file that holds it all. */
private fun saved(file: BackupFile, bytes: ByteArray): String {
    if (runCatching { file.write(bytes) }.isFailure) return NOT_SAVED
    val back = runCatching { file.read() }.getOrNull()
        ?: return "Saved, but it couldn't be read back to check."
    // No number: set against the people on Home it would say how many are private.
    return if (back.contentEquals(bytes)) SAVED else NOT_SAVED
}

@Composable
private fun Said(text: String?) {
    if (text != null) Note(text, Modifier.padding(start = Side, end = Side, top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, LocalBoard.current.ink)
}

private const val LID_MILLIS = 420
private const val LATCH_MILLIS = 80

/** What lies in the case: always these four, whoever is saved, so it tells nothing. Colour, middle across, middle down, turn. */
private class Lying(val aura: Aura, val x: Float, val y: Float, val degrees: Float)

private val inCase = listOf(
    Lying(Aura.OCEAN, 41f, 58f, 7f),
    Lying(Aura.GOLD, 94f, 60f, 174f),
    Lying(Aura.EMBER, 147f, 58f, -6f),
    Lying(Aura.JADE, 199f, 60f, 185f),
)

/**
 * The people, packed: a flat steel case with two latches, made as the Quiet box is. [closing] 0 is open with the
 * lid up behind it, 1 is shut and latched. A picture only, with nothing for a screen reader.
 */
@Composable
private fun Case(closing: () -> Float) = Spacer(
    Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 20.dp).wrapContentWidth(Alignment.CenterHorizontally)
        .widthIn(max = 240.dp).fillMaxWidth().height(112.dp).drawWithCache {
            // Drawn on a field 240 wide and 112 high.
            val u = size.width / 240f
            val v = size.height / 112f
            fun DrawScope.rect(color: Color, x: Float, y: Float, w: Float, h: Float, corner: Float = 5f) =
                drawRoundRect(color, Offset(x * u, y * v), Size(w * u, h * v), CornerRadius(corner * v))
            val plug = 0.68f * minOf(u, v)
            onDrawBehind {
                val t = closing()
                val down = FastOutSlowInEasing.transform(t)
                val latched = ((t * LID_MILLIS - (LID_MILLIS - LATCH_MILLIS)) / LATCH_MILLIS).coerceIn(0f, 1f)
                // The inside, seen over the front edge.
                rect(SteelDark, 0f, 42f, 240f, 40f)
                rect(Rubber, 7f, 47f, 226f, 30f, 3f)
                for (p in inCase) {
                    val turn = Math.toRadians(p.degrees.toDouble())
                    // A plug is measured from its socket, which is 18 units short of its middle.
                    val at = Offset(p.x * u - cos(turn).toFloat() * 18 * plug, p.y * v - sin(turn).toFloat() * 18 * plug)
                    drawPlug(at, p.aura.cord, plug, p.degrees)
                }
                // The lid hangs at the back: [reach] below nothing it stands up and shows its inside.
                val reach = lerp(-42f, 30f, down)
                val top = 44f + minOf(reach, 0f)
                val tall = maxOf(reach, -reach, 0f) + 5f
                if (reach < 0f) {
                    rect(Quiet, 4f, top - 2f, 232f, tall)
                    rect(Steel, 4f, top, 232f, tall)
                    if (tall > 16f) rect(SteelDark, 12f, top + 7f, 216f, tall - 14f, 2f)
                } else {
                    rect(Quiet, 0f, top - 2f, 240f, tall + 4f)
                    rect(Steel, 0f, top - 2f, 240f, tall + 1f)
                    rect(Paint, 0f, top + tall - 4f, 240f, 3f, 1.5f)
                }
                // The hinge.
                rect(Quiet, 34f, 40f, 24f, 5f, 1f)
                rect(Quiet, 182f, 40f, 24f, 5f, 1f)
                // The front, with its lit lip and the shadow under it.
                rect(Quiet, 0f, 76f, 240f, 36f)
                rect(Steel, 0f, 76f, 240f, 32f)
                rect(Paint, 0f, 76f, 240f, 3f, 1.5f)
                // The latches hang open, and snap up over the lid's edge.
                val hasp = lerp(88f, 66f, latched)
                for (x in floatArrayOf(44f, 174f)) {
                    rect(SteelDark, x, 84f, 22f, 14f, 2f)
                    rect(Quiet, x + 3f, hasp + 2f, 16f, 18f, 2f)
                    rect(Paint, x + 3f, hasp, 16f, 18f, 2f)
                    rect(Rubber, x + 7f, hasp + 11f, 8f, 3f, 1f)
                }
            }
        },
)
