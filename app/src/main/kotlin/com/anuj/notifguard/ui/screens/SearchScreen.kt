package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.ui.components.Face
import com.anuj.notifguard.ui.mark
import com.anuj.notifguard.ui.theme.WhiteCord
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.data.Box as MessageBox
import com.anuj.notifguard.ui.Found
import com.anuj.notifguard.ui.LocalInstalledApps
import com.anuj.notifguard.ui.Searchable
import com.anuj.notifguard.ui.clock
import com.anuj.notifguard.ui.components.Detail
import com.anuj.notifguard.ui.components.Empty
import com.anuj.notifguard.ui.components.Field
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.NameText
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.Time
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.dissolve
import com.anuj.notifguard.ui.components.fitsBeside
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.dayLabel
import com.anuj.notifguard.ui.dayOf
import com.anuj.notifguard.ui.discreet
import com.anuj.notifguard.ui.found
import com.anuj.notifguard.ui.search
import com.anuj.notifguard.ui.terms
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One search over what is kept outside the vault. The vault's messages are never so much as asked for. */
@Composable
fun SearchScreen(graph: AppGraph, back: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<Found>?>(null) }
    val apps = LocalInstalledApps.current
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var arriving by remember { mutableStateOf(true) }

    // Words are cleaned once for each list of messages and asked for each thing typed. The last finds stay until the next are ready.
    LaunchedEffect(graph, apps) {
        val labels = apps.associate { it.packageName to it.label }
        val index = combine(graph.repository.messages(MessageBox.INBOX), graph.repository.messages(MessageBox.QUIET), graph.repository.contacts) { inbox, quiet, contacts ->
            val people = contacts.associateBy { it.id }
            discreet(inbox + quiet, contacts).sortedByDescending { it.time }.map { m ->
                val app = labels[m.packageName]?.takeIf { m.packageName !in AppNames.social } ?: AppNames.label(m.packageName)
                Searchable(m, people[m.contactId], app)
            }
        }.flowOn(Dispatchers.Default)
        combine(index, snapshotFlow { query }) { all, asked -> all to asked }
            .mapLatest { (all, asked) ->
                withContext(Dispatchers.Default) {
                    val words = terms(asked)
                    if (words.isEmpty()) null else search(all, words).map { ensureActive(); found(it, words) }
                }
            }
            .collect { hits = it }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(back)
        val list = rememberLazyListState()
        LazyColumn(Modifier.weight(1f).navigationBarsPadding().dissolve(bottom = { list.canScrollForward }), list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "top") {
                if (arriving) LaunchedEffect(Unit) {
                    runCatching { focus.requestFocus() }
                    arriving = false
                }
                Column {
                    ScreenTitle("Search")
                    Field(query, { query = it }, "Search messages", Modifier.padding(horizontal = Side, vertical = 8.dp).focusRequester(focus))
                }
            }
            val shown = hits.takeIf { query.isNotBlank() }
            when {
                query.isBlank() -> item(key = "where") { Note("Looks through the Inbox and the Quiet box.", Modifier.padding(horizontal = Side, vertical = 8.dp)) }
                shown == null -> Unit
                shown.isEmpty() -> item(key = "none") { Empty("Nothing found", "Try fewer letters, or a name.") }
                else -> shown.groupBy { dayOf(it.entry.message.time) }.forEach { (day, ofDay) ->
                    item(key = "day-$day") { Heading(dayLabel(day), Modifier.padding(start = Side, end = Side, top = 12.dp)) }
                    items(ofDay, key = { it.entry.message.id }) { hit ->
                        FoundRow(hit, contacts.firstOrNull { it.id == hit.entry.message.contactId }) {
                            val m = hit.entry.message
                            graph.chats.open(m.notificationKey, m.packageName)
                            // As the page it comes from does: the Inbox reads their messages, the Quiet box reads nothing on a tap.
                            if (m.box == MessageBox.INBOX) m.contactId?.let { scope.launch { graph.repository.markRead(MessageBox.INBOX, it) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FoundRow(hit: Found, contact: Contact?, onOpen: () -> Unit) {
    val board = LocalBoard.current
    val type = MaterialTheme.typography
    val m = hit.entry.message
    val line = remember(hit, board) {
        buildAnnotatedString {
            append(hit.line)
            hit.marks.forEach { addStyle(SpanStyle(color = board.ink, fontWeight = FontWeight.SemiBold), it.first, it.last + 1) }
        }
    }
    Row(
        Modifier.fillMaxWidth().remindable(m).pressable(label = "Open chat", onClick = onOpen).semantics(mergeDescendants = true) {}
            .padding(start = Side, end = Side, top = 8.dp, bottom = 20.dp),
    ) {
        // Nothing connects here, so the face stands alone, level with the name.
        val level = with(LocalDensity.current) { type.titleLarge.lineHeight.toDp() } / 2 - 16.dp
        Box(Modifier.offset(y = level)) {
            if (contact != null) Face(contact, 32.dp) else Face(WhiteCord, mark(m.senderName), 32.dp)
        }
        BoxWithConstraints(Modifier.weight(1f).padding(start = 12.dp)) {
            val time = clock(m.time)
            val under = LocalDensity.current.fontScale > 1.15f || !fitsBeside(hit.entry.title, time, type.titleLarge, constraints.maxWidth)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (under) NameText(hit.entry.title, Modifier.fillMaxWidth(), style = type.titleLarge)
                else Row {
                    NameText(hit.entry.title, Modifier.weight(1f).padding(end = 12.dp).alignByBaseline(), style = type.titleLarge)
                    Time(time, Modifier.alignByBaseline())
                }
                Text(line, style = type.bodyLarge, color = board.sub, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (under) Time(time)
                Detail(if (m.box == MessageBox.QUIET) "${hit.entry.app}, Quiet box" else hit.entry.app)
            }
        }
    }
}
