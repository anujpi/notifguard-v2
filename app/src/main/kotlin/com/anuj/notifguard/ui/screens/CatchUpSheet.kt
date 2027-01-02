package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.CatchUp
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.Held
import com.anuj.notifguard.core.ModeId
import com.anuj.notifguard.core.ModeNow
import com.anuj.notifguard.core.PrivateNames
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.modeEnded
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.data.Box as MessageBox
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.NameText
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.Sheet
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TextReach
import com.anuj.notifguard.ui.components.dissolve
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.discreet
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private const val LINES = 6

/** From how many new messages, and chats, the Quiet box offers a summary. */
private const val MANY = 5
private const val SEVERAL = 2

/** What waited, ready to be summed up, and the newest message of each chat to open it by. */
class Waited(val held: List<Held>, private val newest: Map<String, StoredMessage>) {
    val messages get() = held.size
    val chats get() = newest.size
    val enough get() = messages >= MANY && chats >= SEVERAL

    val sentence get() = "${count(messages, "message")} from ${count(chats, "chat")}"

    fun open(chat: String) = newest[chat]
}

private fun count(n: Int, what: String) = if (n == 1) "1 $what" else "$n ${what}s"

/**
 * [messages] from the Quiet box and the Inbox as the catch-up may show them: what [discreet] lets through, less any
 * chat whose name says somebody private, and with no words quoted that do.
 */
fun waiting(messages: List<StoredMessage>, contacts: List<Contact>): Waited {
    val private = PrivateNames(contacts)
    val byId = contacts.associateBy { it.id }
    val newest = HashMap<String, StoredMessage>()
    val held = discreet(messages, contacts).mapNotNull { m ->
        val contact = m.contactId?.let(byId::get)
        val title = contact?.name?.takeIf { contact.kind == ContactKind.GROUP } ?: m.groupName ?: contact?.name ?: m.senderName
        if (m.mine || private.says(title, m.packageName) || m.groupName?.let { private.says(it, m.packageName) } == true) return@mapNotNull null
        val chat = "${m.box}/${m.contactId}/${m.packageName}/${m.groupName ?: m.senderName.takeIf { contact == null }}"
        if (m.time >= (newest[chat]?.time ?: Long.MIN_VALUE)) newest[chat] = m
        val who = m.groupName?.let { if (private.says(m.senderName, m.packageName)) "Someone" else m.senderName }
        Held(chat, title, who, m.text, m.time, // Whoever is private goes as "Someone" in a group, and their words are not picked out for him to see.
            quotable = who != "Someone" && !private.says(m.text, m.packageName))
    }
    return Waited(held, newest)
}

/** Everything held while [mode] ran: the Quiet box, and what is still unread from the picked people who rested. */
private fun during(mode: ModeNow, quiet: List<StoredMessage>, inbox: List<StoredMessage>, contacts: List<Contact>): Waited {
    val rested = contacts.filter { it.tier == Tier.PICKED && mode.mode !in it.modes }.mapTo(HashSet()) { it.id }
    val theirs = inbox.filter { !it.read && it.contactId in rested }
    return waiting((quiet + theirs).filter { it.time in mode.from..mode.until }, contacts)
}

/** Home's catch-up: [over] is the ended mode the line is about, [shown] the one the sheet is open on. */
class HomeCatchUp(
    val over: ModeNow?,
    val shown: ModeNow?,
    val waiting: Waited?,
    val open: () -> Unit,
    val dismiss: () -> Unit,
    val close: () -> Unit,
)

@Composable
fun rememberCatchUp(graph: AppGraph, guarding: Boolean): HomeCatchUp {
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val now by produceState(System.currentTimeMillis(), settings) {
        while (true) {
            value = System.currentTimeMillis()
            delay(10_000)
        }
    }
    val over = remember(settings, now, guarding) {
        settings.modeEnded(maxOf(now, System.currentTimeMillis()))?.takeIf { guarding && it.until != settings.caughtUp }
    }
    // Kept as numbers, to last through a turn of the phone.
    var saved by rememberSaveable { mutableStateOf<LongArray?>(null) }
    val shown = remember(saved) { saved?.let { ModeNow(ModeId.entries[it[0].toInt()], it[1], it[2]) } }
    val mode = shown ?: over
    // Nothing is read, let alone summed up, unless a mode has just ended.
    val quiet by remember(graph, mode != null) { if (mode != null) graph.repository.messages(MessageBox.QUIET) else flowOf(emptyList()) }
        .collectAsStateWithLifecycle(null)
    val inbox by remember(graph, mode != null) { if (mode != null) graph.repository.messages(MessageBox.INBOX) else flowOf(emptyList()) }
        .collectAsStateWithLifecycle(null)
    val found = remember(mode, quiet, inbox, contacts) {
        val q = quiet
        val i = inbox
        if (mode == null || q == null || i == null) null else during(mode, q, i, contacts)
    }
    val scope = rememberCoroutineScope()
    fun seen(ended: ModeNow) {
        scope.launch { graph.repository.updateSettings { it.copy(caughtUp = ended.until) } }
    }
    return HomeCatchUp(
        over.takeIf { (found?.messages ?: 0) > 0 },
        shown,
        found,
        open = {
            over?.let {
                saved = longArrayOf(it.mode.ordinal.toLong(), it.from, it.until)
                seen(it)
            }
        },
        dismiss = { over?.let(::seen) },
        close = { saved = null },
    )
}

/** One plain line once a mode has ended and something waited. */
@Composable
fun CatchUpLine(catchUp: HomeCatchUp, modifier: Modifier = Modifier) {
    val over = catchUp.over ?: return
    val messages = catchUp.waiting?.messages ?: return
    Column(modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Text(
            "${over.mode.label} is over. ${count(messages, "message")} waited",
            style = MaterialTheme.typography.titleMedium,
            color = LocalBoard.current.ink,
        )
        Row(Modifier.offset(x = -TextReach)) {
            PlateButton("Catch up", tone = ButtonTone.TEXT, onClick = catchUp.open)
            PlateButton("Dismiss", Modifier.padding(start = 8.dp), ButtonTone.TEXT, onClick = catchUp.dismiss)
        }
    }
}

@Composable
fun HomeCatchUpSheet(graph: AppGraph, catchUp: HomeCatchUp, go: (String) -> Unit) {
    CatchUpSheet(graph, catchUp.shown != null, catchUp.waiting, catchUp.close) {
        catchUp.close()
        go(Routes.QUIET)
    }
}

/** On top of the Quiet box, when there is much that is new: the sentence, which opens the sheet. */
@Composable
fun CatchUpWords(new: Waited, modifier: Modifier = Modifier, open: () -> Unit) {
    if (new.enough) PlateButton("Catch up on ${count(new.chats, "chat")}", modifier.offset(x = -TextReach), ButtonTone.TEXT, onClick = open)
}

/** @param onQuiet null on the Quiet box itself, which needs no way there. */
@Composable
fun CatchUpSheet(graph: AppGraph, visible: Boolean, waiting: Waited?, close: () -> Unit, onQuiet: (() -> Unit)? = null) {
    // Held so the sheet still says it while it leaves.
    var said by remember { mutableStateOf<Waited?>(null) }
    LaunchedEffect(visible, waiting) { if (visible && waiting != null) said = waiting }
    val shown = (if (visible) waiting else null) ?: said
    val scope = rememberCoroutineScope()
    // With everything in it gone there is nothing to head a sheet with.
    Sheet(visible && shown != null && shown.messages > 0, shown?.sentence.orEmpty(), close) {
        if (shown == null) return@Sheet
        val chats = remember(shown) { CatchUp.chats(shown.held) }
        val scroll = rememberScrollState()
        Column(Modifier.weight(1f, fill = false).dissolve({ scroll.canScrollBackward }, { scroll.canScrollForward }).verticalScroll(scroll)) {
            chats.take(LINES).forEach { chat ->
                ChatLine(chat.title, chat.count, chat.snippet) {
                    val m = shown.open(chat.chat) ?: return@ChatLine
                    close()
                    graph.chats.open(m.notificationKey, m.packageName)
                    // As the Inbox does on a tap. The Quiet box keeps its count until he looks in it.
                    if (m.box == MessageBox.INBOX) scope.launch { graph.repository.markRead(MessageBox.INBOX, m.contactId) }
                }
            }
            val more = chats.size - LINES
            if (more > 0) Note("and ${count(more, "more chat")}", Modifier.padding(horizontal = Side, vertical = 8.dp))
        }
        if (onQuiet != null) PlateButton(
            "Open Quiet box",
            Modifier.fillMaxWidth().padding(start = Side, end = Side, top = 12.dp),
            ButtonTone.FLAT,
            onClick = onQuiet,
        )
    }
}

/** A chat's name and how many, then the most telling thing said in it. */
@Composable
private fun ChatLine(title: String, count: Int, snippet: String?, open: () -> Unit) {
    val board = LocalBoard.current
    Column(
        Modifier.fillMaxWidth().pressable(label = "Open chat", onClick = open).semantics(mergeDescendants = true) {}
            .heightIn(min = 48.dp).padding(horizontal = Side, vertical = 10.dp),
    ) {
        Row {
            NameText(title, Modifier.weight(1f).alignByBaseline(), MaterialTheme.typography.titleLarge)
            Text(
                "$count",
                Modifier.padding(start = 16.dp).alignByBaseline().clearAndSetSemantics { contentDescription = count(count, "message") },
                style = MaterialTheme.typography.titleLarge,
                color = board.ink,
            )
        }
        if (snippet != null) Text(snippet, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, color = board.sub)
    }
}
