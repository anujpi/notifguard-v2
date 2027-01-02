package com.anuj.notifguard.ui.screens

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box as LayoutBox
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.RawJson
import com.anuj.notifguard.data.DebugEntry
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.appLabel
import com.anuj.notifguard.ui.clock
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Confirm
import com.anuj.notifguard.ui.components.Hairline
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.Time
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.components.TextReach
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.dayLabel
import com.anuj.notifguard.ui.dayOf
import com.anuj.notifguard.ui.discreetLog
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.PlateShape
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun entries(graph: AppGraph): List<DebugEntry>? {
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val log by remember(graph) { graph.repository.debugLog() }.collectAsStateWithLifecycle(null)
    return log?.let { discreetLog(it, contacts) }
}

fun shareSamples(context: Context, entries: List<DebugEntry>) =
    share(context, "raku-samples.json", RawJson.encodeTold(entries.map { it.raw to it.reason }))

/** Made-up values only, oldest first, so that it replays in the order it happened. */
fun testExport(entries: List<DebugEntry>): String = RawJson.encodeSamples(entries.sortedBy { it.id }.mapNotNull { it.sample })

private fun exports(context: Context) = File(context.cacheDir, "debug")

private const val SHARED_FOR = 60 * 60_000L

/**
 * What was written to be shared is a copy of the log in the clear. Deletes what is older than [age]: long enough ago
 * to have been read by whoever it was handed to.
 */
fun dropExports(context: Context, age: Long = 0) {
    val before = System.currentTimeMillis() - age
    exports(context).listFiles()?.filter { age == 0L || it.lastModified() < before }?.forEach { it.delete() }
}

private fun share(context: Context, name: String, json: String) {
    val file = File(exports(context), name)
    file.parentFile?.mkdirs()
    file.writeText(json)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/json")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri("samples", uri)
    context.startActivity(Intent.createChooser(send, "Share samples"))
}

private fun whenLabel(time: Long) = "${dayLabel(dayOf(time))}, ${clock(time)}"

/** The engine's reason codes as he would say them. */
private fun whatHappened(reason: String) = when (val code = reason.substringBefore(". ")) {
    "picked-direct" -> "From a chat that can reach you"
    "picked-group" -> "From a group that can reach you"
    "picked-in-group" -> "Someone who can reach you, in a group"
    "picked-missed-call" -> "Missed call from someone who can reach you"
    "private-direct" -> "Private message, moved to Private"
    "private-group" -> "Private message in a group, moved to Private"
    "private-missed-call" -> "Private missed call, moved to Private"
    "private-activity" -> "Private activity, moved to Private"
    "private-line" -> "WhatsApp's line for all chats, newest from someone private"
    "picked-line" -> "WhatsApp's line for all chats, newest from someone who can reach you"
    "private-summary" -> "Private summary, removed from the shade"
    "summary-kept" -> "Private summary, left in the shade"
    "summary-tucked" -> "Summary line, removed from the shade"
    "summary" -> "Summary line, left alone"
    "allowed" -> "From an allowed app"
    "reminder" -> "An alarm or reminder"
    "guard-off" -> "Guard off, left alone"
    "tucked" -> "Moved to the Quiet box"
    "silenced" -> "Left in the shade with no sound"
    "call" -> "A call, left alone"
    "ongoing" -> "Ongoing notification, left alone"
    else -> code.replace('-', ' ')
}

@Composable
fun DebugScreen(graph: AppGraph, back: () -> Unit, go: (String) -> Unit) {
    val context = LocalContext.current
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val log = entries(graph)
    var confirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val board = LocalBoard.current
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { dropExports(context, SHARED_FOR) } }
    LayoutBox(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(back)
            LazyColumn(Modifier.weight(1f).navigationBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    ScreenTitle("Debug log")
                    Note(
                        "A copy of each notification, kept on this phone. Private names and words are masked. Everyone else's messages are readable.",
                        Modifier.padding(horizontal = Side, vertical = 8.dp),
                    )
                    ToggleRow("Record notifications", "Kept for 7 days. Switching off clears the log.", settings.debugLogging) { on ->
                        scope.launch { graph.repository.updateSettings { it.copy(debugLogging = on) } }
                    }
                    if (!log.isNullOrEmpty()) {
                        FlowRow(
                            Modifier.padding(horizontal = Side, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PlateButton("Share all") { runCatching { shareSamples(context, log) } }
                            if (log.any { it.sample != null }) {
                                PlateButton("Share for testing") {
                                    runCatching { share(context, "raku-test.json", testExport(log)) }
                                }
                            }
                            PlateButton("Clear", tone = ButtonTone.TEXT) { confirm = true }
                        }
                    }
                    if (!log.isNullOrEmpty()) {
                        Note(
                            "Share for testing swaps names, numbers and words for made-up ones. Older entries are left out.",
                            Modifier.padding(horizontal = Side, vertical = 4.dp),
                        )
                    }
                    Hairline(Modifier.padding(start = Side, end = Side, top = 20.dp, bottom = 8.dp))
                    if (log != null && log.isEmpty()) {
                        Note(
                            if (settings.debugLogging) "Nothing recorded yet" else "Turn recording on to start",
                            Modifier.padding(horizontal = Side, vertical = 12.dp),
                        )
                    }
                }
                items(log?.size ?: 0, key = { log!![it].id }) { i ->
                    val e = log!![i]
                    Column(Modifier.fillMaxWidth().pressable { go(Routes.entry(e.id)) }.padding(horizontal = Side, vertical = 12.dp)) {
                        Text(
                            e.raw.title ?: "No title",
                            style = MaterialTheme.typography.titleMedium,
                            color = board.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Note(whatHappened(e.reason), color = board.ink)
                        Time("${appLabel(e.raw.packageName)}, ${whenLabel(e.time)}", Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
        Confirm(confirm, "Clear the log?", "Recorded samples are deleted from this phone.", "Clear", {
            confirm = false
            // What was shared is a copy of it too.
            dropExports(context)
            scope.launch { graph.repository.clearDebugLog() }
        }) { confirm = false }
    }
}

@Composable
fun DebugDetailScreen(graph: AppGraph, id: Long, back: () -> Unit) {
    val context = LocalContext.current
    val entry = entries(graph)?.firstOrNull { it.id == id }
    var copied by remember { mutableStateOf(false) }
    val board = LocalBoard.current
    Column(Modifier.fillMaxSize()) {
        TopBar(back) {
            if (entry != null) PlateButton(if (copied) "Copied" else "Copy JSON", Modifier.padding(end = TextReach)) {
                val clip = ClipData.newPlainText("notification", RawJson.encode(entry.raw, entry.reason))
                // Other people's words: kept out of the clipboard's preview and the keyboard's suggestions.
                clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                copied = true
            }
        }
        if (entry == null) return@Column
        ScreenTitle(appLabel(entry.raw.packageName))
        Column(Modifier.padding(horizontal = Side, vertical = 12.dp)) {
            Note(whatHappened(entry.reason), color = board.ink)
            // How long each leg took, when it pinged.
            entry.reason.substringAfter(". ", "").split(". ").filter { it.isNotEmpty() }.forEach { Note(it) }
            Time(whenLabel(entry.time), Modifier.padding(top = 4.dp))
            if (entry.sample != null) {
                PlateButton("Share for testing", Modifier.padding(top = 12.dp), ButtonTone.FLAT) {
                    runCatching { share(context, "raku-test.json", testExport(listOf(entry))) }
                }
                Note("Every name, number and word is swapped for a made-up one.", Modifier.padding(top = 4.dp))
            } else {
                Note("Recorded before this update, so it has no copy for testing.", Modifier.padding(top = 4.dp))
            }
        }
        LayoutBox(
            Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().padding(start = Side, end = Side, bottom = 12.dp)
                .background(board.low, PlateShape).border(2.dp, board.line, PlateShape)
                .verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(16.dp),
        ) {
            SelectionContainer {
                Text(RawJson.encode(entry.raw, entry.reason), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = board.ink)
            }
        }
    }
}
