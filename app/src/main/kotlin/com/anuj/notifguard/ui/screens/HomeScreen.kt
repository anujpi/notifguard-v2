package com.anuj.notifguard.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AccessStatus
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box as MessageBox
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.TabBarSpace
import com.anuj.notifguard.ui.appLabel
import com.anuj.notifguard.ui.components.Alert
import com.anuj.notifguard.ui.components.Avatar
import com.anuj.notifguard.ui.components.Empty
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.GlyphIcon
import com.anuj.notifguard.ui.components.GuardLever
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.components.NameText
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.Orb
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.PlugAndCord
import com.anuj.notifguard.ui.components.PlugSpace
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.SocketMark
import com.anuj.notifguard.ui.components.Time
import com.anuj.notifguard.ui.components.cordFan
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.coverStatusBar
import com.anuj.notifguard.ui.discreet
import com.anuj.notifguard.ui.stamp
import com.anuj.notifguard.ui.theme.GuardColors
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.colors
import com.anuj.notifguard.ui.theme.cord
import com.anuj.notifguard.ui.theme.moving
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Read on every resume, and once more shortly after: the listener takes a moment to reconnect. */
@Composable
fun rememberAccess(graph: AppGraph): AccessStatus {
    var status by remember { mutableStateOf(graph.access.status()) }
    var resumes by remember { mutableStateOf(0) }
    LifecycleResumeEffect(graph) {
        status = graph.access.status()
        resumes++
        onPauseOrDispose {}
    }
    LaunchedEffect(resumes) {
        delay(1500)
        status = graph.access.status()
    }
    return status
}

private fun warningFor(status: AccessStatus): Pair<String, String>? = when {
    !status.notificationAccess -> "Nothing is guarded yet" to "Notification access is off."
    !status.listenerConnected -> "Android stopped listening" to "Turn notification access off and on again."
    !status.overlay -> "Banners can't show" to "Draw over other apps is off."
    else -> null
}

private fun sentence(guarding: Boolean, chats: Int) = when {
    !guarding -> "Everyone can reach you"
    chats == 0 -> "Nobody can reach you"
    chats == 1 -> "1 chat can reach you"
    else -> "$chats chats can reach you"
}

private fun quietSentence(count: Int) = when (count) {
    0 -> "The Quiet box is empty"
    1 -> "1 message in the Quiet box"
    else -> "$count messages in the Quiet box"
}

@Composable
fun HomeScreen(graph: AppGraph, go: (String) -> Unit, tab: (String) -> Unit) {
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val inbox by remember(graph) { graph.repository.messages(MessageBox.INBOX) }.collectAsStateWithLifecycle(emptyList())
    val quiet by remember(graph) { graph.repository.messages(MessageBox.QUIET) }.collectAsStateWithLifecycle(emptyList())
    val status = rememberAccess(graph)
    val scope = rememberCoroutineScope()

    // The newest message of each chat. The private one is never among the rows, so never in here either.
    val latest = remember(inbox, contacts) {
        discreet(inbox, contacts).groupBy { it.contactId }.mapValues { (_, all) -> all.maxBy { it.time } }
    }
    val people = remember(contacts, latest) {
        contacts.filter { it.tier == Tier.PICKED }
            .sortedWith(compareByDescending<Contact> { latest[it.id]?.time ?: 0L }.thenBy { it.id })
    }
    val private = contacts.any { it.tier == Tier.PRIVATE }
    val quietCount = remember(quiet, contacts) { discreet(quiet, contacts).size }
    val large = LocalDensity.current.fontScale > 1.15f
    val scroll = rememberScrollState()

    Column(Modifier.fillMaxSize().coverStatusBar { scroll.value > 0 }.verticalScroll(scroll)) {
        Header(
            guardOn = settings.guardOn,
            status = status,
            people = people.filter { it.enabled },
            newest = people.firstNotNullOfOrNull { latest[it.id]?.id },
            onGuard = { on -> scope.launch { graph.repository.updateSettings { it.copy(guardOn = on) } } },
            onFix = { go(Routes.SETUP) },
        )
        if (status.guards) warningFor(status)?.let { (title, detail) ->
            Alert(title, detail, "Fix", Modifier.padding(start = Side, end = Side, bottom = 20.dp)) { go(Routes.SETUP) }
        }
        people.forEach { c ->
            val message = latest[c.id]
            key(c.id) {
                PersonRow(
                    c,
                    message,
                    large,
                    onEdit = { go(Routes.editor(c.id)) },
                    onOpen = {
                        if (message != null) {
                            graph.chats.open(message.notificationKey, message.packageName)
                            scope.launch { graph.repository.markRead(MessageBox.INBOX, c.id) }
                        }
                    },
                )
            }
        }
        if (people.isEmpty()) {
            Empty(
                "Pick who can reach you",
                "A person or a group. Everyone else goes quiet.",
                action = "Add someone",
                onAction = { go(Routes.editor(0)) },
            )
        }
        if (private) {
            SocketRow("Private", "Open private messages", { go(Routes.VAULT) }) {
                SocketMark(PlugHole, covered = true)
            }
        }
        if (people.isNotEmpty()) {
            SocketRow("Add someone", "Add someone", { go(Routes.editor(0)) }) {
                Box(
                    Modifier.size(PlugHole).border(2.dp, LocalBoard.current.line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { GlyphIcon(Glyph.PLUS, tint = LocalBoard.current.ink, size = 20.dp) }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth().pressable { go(Routes.QUIET) }.heightIn(min = 56.dp).padding(horizontal = Side),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Note(quietSentence(quietCount), Modifier.weight(1f))
            GlyphIcon(Glyph.NEXT, tint = LocalBoard.current.sub, size = 20.dp)
        }
        Spacer(Modifier.height(TabBarSpace))
    }
}

/** The sentence and the switch, with a cord from the camera for everyone who gets through. */
@Composable
private fun Header(
    guardOn: Boolean,
    status: AccessStatus,
    people: List<Contact>,
    newest: Long?,
    onGuard: (Boolean) -> Unit,
    onFix: () -> Unit,
) {
    val density = LocalDensity.current
    val camera = LocalCamera.current
    val guarding = guardOn && status.guards
    val broken = guardOn && !status.guards
    // Where there is no room for words beside the cords, the cords get a band of their own above them.
    val band = density.fontScale > 1.15f || LocalConfiguration.current.screenWidthDp < 360 || people.size >= 6 || broken
    val crowded = animateFloatAsState(if (guarding) 0f else 1f, moving(tween(450)), label = "crowd")

    // A new message gives the cords one nudge.
    val sway = remember { Animatable(0f) }
    var seen by remember { mutableStateOf(newest) }
    val still = LocalReducedMotion.current
    LaunchedEffect(newest) {
        if (newest == seen) return@LaunchedEffect
        val first = seen == null
        seen = newest
        if (first || still) return@LaunchedEffect
        sway.snapTo(7f)
        sway.animateTo(0f, spring(0.25f, 220f))
    }

    var height by remember { mutableStateOf(0) }
    val from = if (band) 40.dp else 74.dp
    val to = if (band) 110.dp else maxOf(with(density) { height.toDp() } - HeaderFoot - 4.dp, from + 40.dp)
    val cords = people.map { it.aura.cord }
    Box(
        Modifier
            .fillMaxWidth()
            .onSizeChanged { height = it.height }
            .cordFan(cords, camera, from, to, { crowded.value }, { sway.value }),
    ) {
        val bar = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
        val top = if (band) maxOf(118.dp, bar + 8.dp) else bar + 30.dp
        Column(Modifier.fillMaxWidth().padding(start = Side, end = Side, top = top, bottom = HeaderFoot)) {
            Text(
                sentence(guarding, people.size),
                // Stops short of the camera, so the cords that drop from it never touch a word.
                (if (band || people.isEmpty() && guarding) Modifier else Modifier.widthIn(max = minOf(190.dp, camera.x - Side - 8.dp)))
                    .semantics { heading() },
                style = MaterialTheme.typography.displayMedium.copy(lineBreak = LineBreak.Heading),
                color = LocalBoard.current.ink,
            )
            if (broken) {
                val (title, detail) = warningFor(status) ?: return@Column
                Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Heading(title)
                        Note(detail, Modifier.padding(top = 2.dp))
                    }
                    PlateButton("Fix", Modifier.padding(start = 12.dp), onClick = onFix)
                }
            } else {
                GuardLever(guardOn, onGuard, Modifier.padding(top = 20.dp))
            }
        }
    }
}

private val HeaderFoot = 20.dp

/** The socket that sits where a person's plug goes in, for the rows that have no cord. */
private val PlugHole = 42.dp

@Composable
private fun SocketRow(title: String, label: String, onClick: () -> Unit, socket: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .heightIn(min = 64.dp)
            .padding(start = Side, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.headlineLarge, color = LocalBoard.current.ink)
        Box(Modifier.width(PlugSpace).padding(start = 1.dp)) { socket() }
    }
}

/**
 * One person: the name opens the editor, their latest message opens the chat, and their cord comes in
 * beside the name. With no message to open, the whole row goes to the editor.
 */
@Composable
private fun PersonRow(c: Contact, message: StoredMessage?, large: Boolean, onEdit: () -> Unit, onOpen: () -> Unit) {
    val board = LocalBoard.current
    val open = message.takeIf { c.enabled }
    val unread = open != null && !open.read
    val time = open?.let { stamp(it.time) }
    // Large text or a long name needs the whole line, so the time moves down.
    val timeBelow = large || c.name.length > 18
    val edit = Modifier.semantics(mergeDescendants = true) { contentDescription = "Edit ${c.name}" }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (open == null) Modifier.pressable(onClick = onEdit).then(edit) else Modifier)
            .padding(bottom = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (open != null) Modifier.pressable(onClick = onEdit).then(edit) else Modifier)
                    .heightIn(min = 48.dp)
                    .padding(start = Side, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NameText(c.name, Modifier.weight(1f), maxLines = 3)
                if (time != null && !timeBelow) Time(time, Modifier.padding(start = 10.dp, top = 6.dp), strong = unread)
            }
            if (open == null) {
                Text(
                    if (c.enabled) "No messages yet" else "Switched off",
                    Modifier.padding(start = Side, end = 12.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = board.sub,
                )
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .pressable(label = "Open chat", onClick = onOpen)
                        .semantics(mergeDescendants = true) { if (unread) stateDescription = "Unread" }
                        .heightIn(min = 48.dp)
                        .padding(start = Side, end = 12.dp),
                ) {
                    val body = if (open.groupName != null) "${open.senderName}: ${open.text}" else open.text
                    if (timeBelow && time != null) Time(time, Modifier.padding(bottom = 2.dp), strong = unread)
                    Text(
                        body,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (unread) FontWeight.SemiBold else FontWeight(450)),
                        color = if (unread) board.ink else board.sub,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        PlugAndCord(c.aura.cord, c.enabled, Modifier.height(48.dp))
    }
}

/** One message from a picked person or group. Groups lead with the group's name. */
@Composable
fun MessageRow(m: StoredMessage, contact: Contact?, unread: Boolean = !m.read, time: String = stamp(m.time), onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(label = "Open chat", onClick = onClick).padding(start = 16.dp, end = Side, top = 9.dp, bottom = 9.dp),
    ) {
        if (contact != null) Avatar(contact, 48.dp, energy = if (unread) 1f else 0.5f)
        else Orb(Aura.ICE, 48.dp, energy = 0.2f)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(top = 3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        m.groupName ?: contact?.name ?: m.senderName,
                        Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleMedium,
                        color = GuardColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (unread) {
                        Box(
                            Modifier.padding(start = 8.dp).size(7.dp).clip(CircleShape)
                                .background(contact?.aura?.colors?.edge ?: GuardColors.Ember)
                                .semantics { contentDescription = "Unread" },
                        )
                    }
                }
                Text(time, style = MaterialTheme.typography.bodySmall, color = GuardColors.Muted, modifier = Modifier.padding(start = 12.dp))
            }
            val body = if (m.groupName != null) "${m.senderName}: ${m.text}" else m.text
            Text(body, style = MaterialTheme.typography.bodyMedium, color = if (unread) GuardColors.Text else GuardColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(appLabel(m.packageName), style = MaterialTheme.typography.bodySmall, color = GuardColors.Muted.copy(alpha = 0.75f))
        }
    }
}
