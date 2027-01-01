package com.anuj.notifguard.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box as LayoutBox
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.anuj.notifguard.ui.components.Empty
import com.anuj.notifguard.ui.components.Face
import com.anuj.notifguard.ui.components.Hairline
import com.anuj.notifguard.ui.components.Lanes
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.SocketMark
import com.anuj.notifguard.ui.components.Time
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.dayLabel
import com.anuj.notifguard.ui.dayOf
import com.anuj.notifguard.ui.discreetLog
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.PlateShape
import com.anuj.notifguard.ui.theme.WhiteCord
import java.io.File
import kotlinx.coroutines.launch

@Composable
private fun entries(graph: AppGraph): List<DebugEntry>? {
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val log by remember(graph) { graph.repository.debugLog() }.collectAsStateWithLifecycle(null)
    return log?.let { discreetLog(it, contacts) }
}

fun shareSamples(context: Context, entries: List<DebugEntry>) {
    val file = File(context.cacheDir, "debug/notifguard-samples.json")
    file.parentFile?.mkdirs()
    file.writeText(RawJson.encodeList(entries.map { it.raw }))
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/json")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri("samples", uri)
    context.startActivity(Intent.createChooser(send, "Share samples"))
}

private fun whenLabel(time: Long) = "${dayLabel(dayOf(time))}, ${clock(time)}"

/** What happened to it: plugged through, kept behind the shutter, or left unconnected. */
@Composable
private fun Mark(reason: String) {
    val rang = reason.startsWith("picked") || reason in setOf("allowed", "reminder", "guard-off")
    LayoutBox(Modifier.size(MarkSize), contentAlignment = Alignment.Center) {
        SocketMark(MarkSize, covered = reason.startsWith("private"))
        if (rang) Face(WhiteCord, null, MarkSize * 0.74f)
    }
}

private val MarkSize = 32.dp

@Composable
fun DebugScreen(graph: AppGraph, back: () -> Unit, go: (String) -> Unit) {
    val context = LocalContext.current
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val log = entries(graph)
    var confirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val board = LocalBoard.current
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
                    ToggleRow("Record notifications", null, settings.debugLogging) { on ->
                        scope.launch { graph.repository.updateSettings { it.copy(debugLogging = on) } }
                    }
                    if (!log.isNullOrEmpty()) {
                        Row(Modifier.padding(horizontal = Side, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PlateButton("Share all") { runCatching { shareSamples(context, log) } }
                            PlateButton("Clear", tone = ButtonTone.LINE) { confirm = true }
                        }
                    }
                    Hairline(Modifier.padding(start = Side, end = Side, top = 20.dp, bottom = 8.dp))
                    if (log != null && log.isEmpty()) {
                        Empty(
                            "Nothing recorded",
                            if (settings.debugLogging) "Ask someone to message you, then look here." else "Turn recording on, then ask someone to message you.",
                        )
                    }
                }
                items(log?.size ?: 0, key = { log!![it].id }) { i ->
                    val e = log!![i]
                    Row(Modifier.fillMaxWidth().pressable { go(Routes.entry(e.id)) }.padding(horizontal = Side, vertical = 12.dp)) {
                        Mark(e.reason)
                        Column(Modifier.weight(1f).padding(start = Lanes.Single - Side - MarkSize)) {
                            Text(
                                e.raw.title ?: "No title",
                                style = MaterialTheme.typography.titleMedium,
                                color = board.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Note(e.reason, color = board.ink)
                            Time("${appLabel(e.raw.packageName)}, ${whenLabel(e.time)}", Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
        Confirm(confirm, "Clear the log?", "Recorded samples are deleted from this phone.", "Clear", {
            confirm = false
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
            if (entry != null) PlateButton(if (copied) "Copied" else "Copy JSON") {
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("notification", RawJson.encode(entry.raw)))
                copied = true
            }
        }
        if (entry == null) return@Column
        ScreenTitle(appLabel(entry.raw.packageName))
        Row(Modifier.padding(horizontal = Side, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Mark(entry.reason)
            Column(Modifier.padding(start = Lanes.Single - Side - MarkSize)) {
                Note(entry.reason, color = board.ink)
                Time(whenLabel(entry.time))
            }
        }
        LayoutBox(
            Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().padding(start = Side, end = Side, bottom = 12.dp)
                .background(board.low, PlateShape).border(2.dp, board.line, PlateShape)
                .verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(16.dp),
        ) {
            SelectionContainer {
                Text(RawJson.encode(entry.raw), fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp, color = board.ink)
            }
        }
    }
}
