package com.anuj.notifguard.ui.screens

import com.anuj.notifguard.ui.standing
import com.anuj.notifguard.TURN_AGAIN
import com.anuj.notifguard.ui.components.BarFade
import com.anuj.notifguard.ui.components.QuietFront
import com.anuj.notifguard.ui.components.leftCord
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.saveable.rememberSaveable
import com.anuj.notifguard.ui.clock
import com.anuj.notifguard.ui.line
import com.anuj.notifguard.data.chat
import com.anuj.notifguard.ui.components.TextReach
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.answerTo
import com.anuj.notifguard.ui.components.Later
import com.anuj.notifguard.ui.components.LocalAnswer
import com.anuj.notifguard.ui.sideInsets
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AccessStatus
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.linkedByNumber
import com.anuj.notifguard.data.Box as MessageBox
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.TabBarSpace
import com.anuj.notifguard.ui.components.Alert
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.GlyphIcon
import com.anuj.notifguard.ui.components.GuardLever
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.components.fitsBeside
import com.anuj.notifguard.ui.components.NameText
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.Patch
import com.anuj.notifguard.ui.components.PatchCord
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.SocketMark
import com.anuj.notifguard.ui.components.Time
import com.anuj.notifguard.ui.components.patch
import com.anuj.notifguard.ui.components.patchSocket
import com.anuj.notifguard.ui.components.pluggable
import com.anuj.notifguard.ui.components.Pulse
import com.anuj.notifguard.ui.components.rememberGrip
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.components.rememberPatch
import com.anuj.notifguard.ui.coverStatusBar
import com.anuj.notifguard.ui.discreet
import com.anuj.notifguard.ui.stamp
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.WhiteCord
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
    LaunchedEffect(graph) { graph.access.changes.collect { status = graph.access.status() } }
    return status
}

private fun warningFor(status: AccessStatus, byNumber: Boolean = false, counts: Boolean = false): Pair<String, String>? = when {
    !status.notificationAccess -> "The guard can't work" to "Notification access is off, so nothing is held back."
    !status.listenerConnected && !status.connecting -> "The guard stopped" to "Android cut it off. $TURN_AGAIN"
    !status.overlay -> "Banners can't show" to "Show over other apps is off."
    byNumber && !status.contacts -> "Numbers can't be matched" to "Someone is linked by phone number, and Contacts access is off."
    counts && !status.notifications -> "Private messages can't show" to "Allow notifications to see on the lock screen and in the shade that one came."
    else -> null
}

private fun sentence(guarding: Boolean, chats: Int) = when {
    !guarding -> "Everyone can reach you"
    chats == 0 -> "Nobody can reach you"
    chats == 1 -> "1 chat can reach you"
    else -> "$chats chats can reach you"
}

@Composable
fun HomeScreen(graph: AppGraph, go: (String) -> Unit, tab: (String) -> Unit) {
    val saved by graph.repository.contacts.collectAsStateWithLifecycle()
    val locked by graph.repository.locked.collectAsStateWithLifecycle()
    // As it is at this hour: whoever is off at night hangs loose until morning.
    val contacts = standing(saved)
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    // Only the newest of each, and null until read: "No messages yet" must not show before that.
    val inbox by remember(graph) { graph.repository.latest(MessageBox.INBOX) }.collectAsStateWithLifecycle(null)
    val hidden = remember(saved) { saved.filter { it.tier == Tier.PRIVATE }.mapTo(HashSet()) { it.id } }
    val quietCount by remember(graph, hidden) { graph.repository.unreadCount(MessageBox.QUIET, hidden) }.collectAsStateWithLifecycle(null)
    val status = rememberAccess(graph)
    val scope = rememberCoroutineScope()

    // The newest message of each chat. The private one is never among the rows, so never in here either.
    val latest = remember(inbox, contacts) {
        discreet(inbox.orEmpty(), contacts).associateBy { it.contactId }
    }
    val people = remember(contacts, latest) {
        contacts.filter { it.tier == Tier.PICKED }
            .sortedWith(compareByDescending<Contact> { latest[it.id]?.time ?: 0L }.thenBy { it.id })
    }
    val private = contacts.any { it.tier == Tier.PRIVATE }
    val unheard = rememberUnheard(graph, contacts, latest.keys.takeIf { inbox != null }, quietCount)
    val large = LocalDensity.current.fontScale > 1.15f
    val scroll = rememberScrollState()
    val board = LocalBoard.current
    val guarding = settings.guardOn && status.guards
    val update by graph.updates.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { graph.updates.lookNowAndThen() }
    val mode = modeNow(settings)?.takeIf { guarding }
    val catchUp = rememberCatchUp(graph, guarding && !locked)
    // With nobody picked there is one spare cord, and its plug hangs by the empty socket.
    val cords = remember(people) {
        if (people.isEmpty()) listOf(PatchCord(SPARE, WhiteCord, plugged = false))
        else people.map { PatchCord(it.id, it.aura.cord, it.kind == ContactKind.GROUP, it.enabled) }
    }
    val patch = rememberPatch(cords)
    val grip = rememberGrip()
    // For the whole visit: taken away at the first pull, every row would jump under the finger.
    val hint = remember { !graph.repository.settings.value.pulledOne }
    // Whoever was unplugged last can be given a time to come back.
    var unplugged by rememberSaveable { mutableStateOf<Long?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val answerable by graph.chats.answerable.collectAsStateWithLifecycle()
    val answer = LocalAnswer.current
    fun plug(c: Contact, on: Boolean, backAt: Long? = null) {
        if (!on) unplugged = c.id
        scope.launch {
            // As it is now: it may have changed while the plug was in the air.
            graph.repository.contacts.value.firstOrNull { it.id == c.id }?.let { graph.repository.saveContact(it.turned(on, System.currentTimeMillis(), backAt)) }
        }
    }
    val crowded = animateFloatAsState(if (guarding) 0f else 1f, moving(tween(450)), label = "crowd")
    val pulse = remember { Pulse() }
    val sway = rememberNudge(people.firstNotNullOfOrNull { latest[it.id] }, pulse)

    // A phone on its side has no height to spare: the box scrolls with the rest, and no cord runs to it.
    val low = LocalConfiguration.current.screenHeightDp < 560
    var front by remember { mutableIntStateOf(0) }
    val camera = LocalCamera.current
    Column(
        Modifier.fillMaxSize().coverStatusBar { scroll.value.toFloat() }
            .then(if (low) Modifier else Modifier.leftCord(camera, board.line, { scroll.value.toFloat() }, { crowded.value }, { front })),
    ) {
    Column(
        Modifier.weight(1f).fillMaxWidth().fadeBeside(board.ground, if (low) 0.dp else Side - 4.dp).verticalScroll(scroll)
            .patch(patch, camera, board.line, board.isLight, { crowded.value }, { sway.value }, grip, pulse),
    ) {
        Header(
            guardOn = settings.guardOn,
            status = status,
            locked = locked,
            chats = people.count { it.enabled && (mode == null || mode.mode in it.modes) },
            onGuard = { on -> scope.launch { graph.repository.updateSettings { it.guard(on) } } },
            backAt = settings.guardBackAt,
            onBackAt = { at -> scope.launch { graph.repository.updateSettings { if (it.guardOn) it else it.guard(false, at) } } },
            onFix = { go(Routes.SETUP) },
            hint = if (hint && people.isNotEmpty()) "Pull a plug out to switch someone off." else null,
        )
        if (mode != null) ModeLine(graph, mode, Clear) else CatchUpLine(catchUp, Clear)
        if (locked) Alert("NotifGuard can't read what it saved", "Your phone hasn't handed it the key. Nothing is held back until it does.", null, Modifier.padding(start = Side, end = Patch.Room, top = 10.dp, bottom = 16.dp))
        else if (status.guards) warningFor(status, contacts.any { it.linkedByNumber }, (settings.privateInShade || settings.privateOnLock) && contacts.any { it.enabled && it.tier == Tier.PRIVATE })?.let { (title, detail) ->
            Alert(title, detail, "Fix", Modifier.padding(start = Side, end = Patch.Room, top = 10.dp, bottom = 16.dp)) { go(Routes.SETUP) }
        }
        (if (inbox == null) emptyList() else people).forEach { c ->
            val message = latest[c.id]
            key(c.id) {
                PersonRow(
                    c,
                    message,
                    large,
                    Modifier.patchSocket(patch, c.id).pluggable(grip, c.id, c.enabled) { on ->
                        plug(c, on)
                        if (!settings.pulledOne) scope.launch { graph.repository.updateSettings { it.copy(pulledOne = true) } }
                    },
                    onPlug = { plug(c, it) },
                    later = if (!c.enabled && (c.id == unplugged || c.backAt != null)) { { at -> plug(c, false, at) } } else null,
                    onAnswer = if (message != null && !message.read && message.chat in answerable) { { answer(message) } } else null,
                    onEdit = { go(Routes.editor(c.id)) },
                    onOpen = {
                        if (message != null) {
                            graph.chats.open(message.notificationKey, message.packageName)
                            scope.launch { graph.repository.markRead(MessageBox.INBOX, c.id) }
                        }
                    },
                    unheard = c.id in unheard,
                )
                if (message == null && c.enabled) MaybeThem(graph, c, unheard[c.id], Modifier.padding(end = Patch.Room))
            }
        }
        if (people.isNotEmpty() && guarding && !locked && mode == null) Suggestion(graph, contacts, Modifier.padding(end = Patch.Room))
        if (people.isEmpty() && !locked) {
            // Plugged in, it wants somebody to go to. It hangs loose again by the time he is back.
            FirstSocket(Modifier.patchSocket(patch, SPARE).pluggable(grip, SPARE, false) { adding = true }) { adding = true }
        }
        Spacer(Modifier.height(8.dp))
        if (private) {
            SmallRow("Private", "Open private messages", { go(Routes.VAULT) }) { SocketMark(Patch.SocketSize, covered = true) }
        }
        if (people.isNotEmpty()) {
            SmallRow("Add someone", "Add someone", { adding = true }) { GlyphIcon(Glyph.PLUS, Modifier.offset(x = 5.dp), board.ink, 24.dp) }
        }
        update.release?.let { new ->
            SmallRow("NotifGuard ${new.version} is out", null, { go(Routes.FEEDBACK) }) { GlyphIcon(Glyph.NEXT, Modifier.offset(x = 5.dp), board.sub, 20.dp) }
        }
        if (low) QuietFront(quietCount) { go(Routes.QUIET) }
        Spacer(Modifier.height(TabBarSpace))
    }
    if (!low) QuietFront(quietCount, Modifier.onSizeChanged { front = it.height }) { go(Routes.QUIET) }
    }
    AddSheet(graph, adding, { adding = false }, go)
    HomeCatchUpSheet(graph, catchUp, go)
}

/** [fadeIntoBoard], but not over the left margin [from] the edge: the cord there runs whole into the box. */
private fun Modifier.fadeBeside(ground: Color, from: Dp): Modifier = drawWithCache {
    val top = size.height - BarFade.toPx()
    val fade = Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground), top, size.height)
    val left = from.toPx()
    onDrawWithContent {
        drawContent()
        drawRect(fade, Offset(left, top), Size(size.width - left, BarFade.toPx()))
    }
}

private const val SPARE = 0L

/** Everything on Home but the cords stops here at the right, clear of them. */
private val Clear = Modifier.padding(start = Side, end = Patch.Room)

/** A new message gives the cords one nudge, and sends a light down the cord of whoever wrote it. */
@Composable
private fun rememberNudge(message: StoredMessage?, pulse: Pulse): Animatable<Float, AnimationVector1D> {
    val newest = message?.id
    val sway = remember { Animatable(0f) }
    var seen by remember { mutableStateOf(newest) }
    val still = LocalReducedMotion.current
    LaunchedEffect(newest) {
        if (newest == seen) return@LaunchedEffect
        val first = seen == null
        seen = newest
        if (first || still) return@LaunchedEffect
        message?.contactId?.let { launch { pulse.send(it, up = message.mine) } }
        if (message?.mine == true) return@LaunchedEffect
        sway.snapTo(7f)
        sway.animateTo(0f, spring(0.25f, 220f))
    }
    return sway
}

/** The sentence and the switch, in the same place whatever they say. The cords pass over the top of them and down the right. */
@Composable
private fun Header(guardOn: Boolean, status: AccessStatus, chats: Int, onGuard: (Boolean) -> Unit, onFix: () -> Unit, hint: String?, backAt: Long?, onBackAt: (Long?) -> Unit, locked: Boolean) {
    val broken = guardOn && !status.guards
    Column(Modifier.fillMaxWidth().padding(top = 86.dp, bottom = 12.dp).then(Clear)) {
        Text(
            sentence(guardOn && status.guards && !locked, chats),
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.displayMedium.copy(lineBreak = LineBreak.Heading),
            color = LocalBoard.current.ink,
            minLines = 2,
        )
        val warning = if (broken) warningFor(status) else null
        if (warning != null) {
            Text(warning.first, Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = LocalBoard.current.ink)
            Note(warning.second, Modifier.padding(top = 4.dp))
            PlateButton("Fix", Modifier.padding(top = 12.dp), onClick = onFix)
        } else {
            GuardLever(guardOn, onGuard, Modifier.padding(top = 16.dp))
            if (!guardOn) Later(backAt, "Off", Modifier.padding(top = 4.dp), onBackAt)
            else if (hint != null) Note(hint, Modifier.padding(top = 10.dp))
        }
    }
}

/** Nobody picked yet: an empty socket with a loose plug beside it. */
@Composable
private fun FirstSocket(socket: Modifier, onAdd: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Pick who can reach you",
                Modifier.weight(1f).padding(start = Side, end = 12.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineLarge.copy(lineBreak = LineBreak.Heading),
                color = LocalBoard.current.ink,
            )
            Spacer(socket.size(Patch.SocketRoom, 48.dp))
        }
        Note("A person or a group. Everyone else goes quiet.", Modifier.padding(top = 4.dp).then(Clear))
        PlateButton("Add someone", Modifier.padding(start = Side, top = 20.dp), onClick = onAdd)
    }
}

/** Somewhere to go that isn't a person, so a size down from one. No cord runs down here, so its mark ends on the page's edge. */
@Composable
private fun SmallRow(title: String, label: String?, onClick: () -> Unit, mark: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick = onClick)
            .then(if (label != null) Modifier.semantics(mergeDescendants = true) { contentDescription = label } else Modifier)
            .heightIn(min = 48.dp)
            .padding(start = Side, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink)
        Box(Modifier.padding(end = Side).size(Patch.SocketSize), contentAlignment = Alignment.CenterEnd) { mark() }
    }
}

/**
 * One person: the name opens the editor, their latest message opens the chat, and their cord comes in
 * beside the name. With no message to open, the whole row goes to the editor.
 *
 * 4 dp from name to message and 24 to the next name, whatever they hold. Both reach into those gaps to be 48 dp to the touch.
 */
@Composable
private fun PersonRow(c: Contact, message: StoredMessage?, large: Boolean, socket: Modifier, onPlug: (Boolean) -> Unit, later: ((Long?) -> Unit)?, onAnswer: (() -> Unit)?, onEdit: () -> Unit, onOpen: () -> Unit, unheard: Boolean = false) {
    val board = LocalBoard.current
    val open = message.takeIf { c.enabled }
    val unread = open != null && !open.read
    val time = open?.let { stamp(it.time) }.orEmpty()
    val headline = MaterialTheme.typography.headlineLarge
    val density = LocalDensity.current
    val sides = sideInsets()
    val room = with(density) { (LocalConfiguration.current.screenWidthDp.dp - Side - Patch.SocketRoom).roundToPx() } -
        sides.getLeft(density, LayoutDirection.Ltr) - sides.getRight(density, LayoutDirection.Ltr)
    val under = large || !fitsBeside(c.name, time, headline, room)
    val nothing = if (unheard) "Not heard from yet" else "No messages yet"
    // The description stands in for everything inside, so what else is there to see is said as the state.
    val state = when {
        !c.enabled -> c.backAt?.let { "Switched off until ${clock(it)}" } ?: "Switched off"
        open == null -> nothing
        under -> null
        else -> time
    }
    val edit = Modifier.pressable(onClick = onEdit).semantics(mergeDescendants = true) {
        contentDescription = "Edit ${c.name}"
        if (state != null) stateDescription = state
        // What pulling the plug does, for whoever can't.
        customActions = listOf(CustomAccessibilityAction(if (c.enabled) "Unplug, switch off" else "Plug in, switch on") { onPlug(!c.enabled); true })
    }
    Column(Modifier.fillMaxWidth().then(if (open == null) edit else Modifier)) {
        Row(Modifier.fillMaxWidth().then(if (open != null) edit else Modifier).padding(top = 8.dp, bottom = 4.dp)) {
            Row(Modifier.weight(1f).padding(start = Side), verticalAlignment = Alignment.Top) {
                NameText(c.name, Modifier.weight(1f))
                // On the name's first line however long it is. Large text or a long word leaves no room for both, so it goes under the message.
                if (open != null && !under) Time(time, Modifier.padding(start = 10.dp, top = 11.dp), strong = unread)
            }
            Spacer(socket.size(Patch.SocketRoom, with(LocalDensity.current) { MaterialTheme.typography.headlineLarge.lineHeight.toDp() }))
        }
        if (open == null) {
            if (c.backAt == null) Note(if (c.enabled) nothing else "Switched off", Modifier.padding(bottom = if (later == null) 16.dp else 0.dp).then(Clear))
            if (later != null) Later(c.backAt, "Switched off", Modifier.offset(y = if (c.backAt == null) 0.dp else (-12).dp).padding(bottom = if (c.backAt == null) 2.dp else 0.dp).then(Clear), later)
        } else {
            val words = @Composable { modifier: Modifier ->
                Column(
                    modifier.pressable(label = "Open chat", onClick = onOpen)
                        .semantics(mergeDescendants = true) { if (unread) stateDescription = "Unread" }
                        .padding(start = Side, bottom = if (onAnswer != null && large) 0.dp else 16.dp),
                ) {
                    Text(
                        open.line,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (unread) board.ink else board.sub,
                        maxLines = if (unread) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (under) Time(time, Modifier.padding(top = 4.dp), strong = unread)
                }
            }
            val reply = @Composable { modifier: Modifier ->
                PlateButton("Reply", modifier.semantics { contentDescription = answerTo(open, c.name) }, ButtonTone.TEXT, onClick = onAnswer ?: {})
            }
            when {
                onAnswer == null -> words(Modifier.fillMaxWidth().padding(end = Patch.Room))
                large -> {
                    words(Modifier.fillMaxWidth().padding(end = Patch.Room))
                    reply(Modifier.padding(start = Side - TextReach, bottom = 2.dp))
                }
                // Beside the words, on their first line, its 48 dp reaching into the space above and below.
                else -> Row(Modifier.fillMaxWidth().padding(end = Patch.Room)) {
                    words(Modifier.weight(1f))
                    reply(
                        Modifier.padding(start = 12.dp - TextReach).offset(x = TextReach)
                            .height(with(density) { MaterialTheme.typography.bodyLarge.lineHeight.toDp() }).wrapContentHeight(unbounded = true),
                    )
                }
            }
        }
    }
}
