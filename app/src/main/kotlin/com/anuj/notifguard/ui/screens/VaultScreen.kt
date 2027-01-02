package com.anuj.notifguard.ui.screens

import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.imePadding
import com.anuj.notifguard.ui.line
import com.anuj.notifguard.data.chat
import com.anuj.notifguard.ui.components.AnswerBar
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.anuj.notifguard.ui.components.drawPassing
import com.anuj.notifguard.ui.components.drawPlug
import com.anuj.notifguard.ui.components.drawShutter
import com.anuj.notifguard.ui.components.TAIL
import androidx.compose.foundation.Canvas
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.TextCleaner
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box as MessageBox
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.VaultLock
import com.anuj.notifguard.ui.appLabel
import com.anuj.notifguard.ui.clock
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Confirm
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.Empty
import com.anuj.notifguard.ui.components.Face
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.LaneRow
import com.anuj.notifguard.ui.components.Lanes
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.components.RingFollows
import com.anuj.notifguard.ui.components.NameText
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TextReach
import com.anuj.notifguard.ui.components.Time
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.dissolve
import com.anuj.notifguard.ui.components.lanePage
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.components.singleLane
import com.anuj.notifguard.ui.dayLabel
import com.anuj.notifguard.ui.dayOf
import com.anuj.notifguard.ui.stamp
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.WhiteCord
import com.anuj.notifguard.ui.theme.cord
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch

/** Shows [content] only after the phone's owner proves it is them. */
@Composable
fun Gate(vault: VaultLock, onBack: () -> Unit, content: @Composable () -> Unit) {
    // Not lifecycle-aware: a lock taken on the way out must be known before the first frame back.
    val unlocked by vault.unlocked.collectAsState()
    // Ask by itself once, on the way in. Leaving locks again, and that must not bring the prompt back.
    var asked by rememberSaveable { mutableStateOf(vault.unlocked.value) }
    val reduced = LocalReducedMotion.current
    // Unlocking lifts the shutter, then shows what is behind it. Locking cuts, so nothing private lingers on screen.
    val transition: AnimatedContentTransitionScope<Boolean>.() -> ContentTransform = {
        if (targetState && !reduced) fadeIn(tween(200, delayMillis = 220)) togetherWith fadeOut(tween(100, delayMillis = 220))
        else EnterTransition.None togetherWith ExitTransition.None
    }
    AnimatedContent(unlocked, transitionSpec = transition, label = "gate") { open ->
        if (open) content()
        else {
            val lift = this.transition.animateFloat({ tween(if (reduced) 0 else 240) }, label = "shutter") { if (it == EnterExitState.PostExit) 1f else 0f }
            LockedDoor(vault, onBack, lift, askNow = !asked) { asked = true }
        }
    }
}

@Composable
private fun LockedDoor(
    vault: VaultLock,
    onBack: () -> Unit,
    lift: State<Float>,
    askNow: Boolean,
    onAsked: () -> Unit,
) {
    val context = LocalContext.current
    val board = LocalBoard.current
    val possible = remember { vault.available() }
    var error by remember { mutableStateOf<String?>(null) }
    val unlock = {
        error = null
        vault.unlock { error = it }
    }
    LaunchedEffect(Unit) {
        if (possible && askNow) {
            onAsked()
            unlock()
        }
    }
    // Somebody's cord goes in under the cover. It is white, so it says nothing about whose.
    var cover by remember { mutableStateOf(Offset.Unspecified) }
    // Where this page starts: its sides may be kept clear of the camera and the bar.
    var page by remember { mutableStateOf(Offset.Zero) }
    val door = { if (cover.isSpecified) cover - page else cover }
    Column(Modifier.fillMaxSize().onGloballyPositioned { page = it.positionInRoot() }.background(board.ground).cordTo(door)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // Everything sits low, by the button, and the cord has the room above to come down in.
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = Side),
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Spacer(Modifier.height(CordRoom))
                    Cover(
                        lift,
                        Modifier
                            .size(CoverSize)
                            .onGloballyPositioned { cover = it.boundsInRoot().center }
                            .clip(CircleShape)
                            .clickable(remember { MutableInteractionSource() }, null, possible, "Unlock", Role.Button) { unlock() },
                    )
                    Text(
                        "Private",
                        Modifier.padding(top = 28.dp).semantics { heading() },
                        style = MaterialTheme.typography.displayMedium,
                        color = board.ink,
                    )
                    Note(
                        if (possible) error ?: "Your fingerprint or PIN opens this."
                        else "Your phone has no screen lock. Set a PIN or fingerprint, then come back.",
                        // A failed unlock is said as it appears.
                        Modifier.padding(top = 8.dp, bottom = 32.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            TopBar(onBack)
        }
        PlateButton(
            if (possible) "Unlock" else "Open security settings",
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Side).padding(bottom = 20.dp),
        ) {
            if (possible) unlock() else runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
        }
    }
}

private val CoverSize = 140.dp
/** Kept above the cover on a short screen or at large text, so the cord still has somewhere to turn. */
private val CordRoom = 136.dp

/** The socket with its steel cover shut over it, the same one as on Home. [lift] 0..1 slides the cover up and out. */
@Composable
private fun Cover(lift: State<Float>, modifier: Modifier = Modifier) {
    val rim = LocalBoard.current.line
    Canvas(modifier) { drawShutter(center, size.minDimension / 2, rim, lift.value) }
}

/** One thin cord from the camera, out to the right and round in one wide curve into a plug in the side of the socket at [to]. */
private fun Modifier.cordTo(to: () -> Offset): Modifier = composed {
    val camera = LocalCamera.current
    drawWithCache {
        val dp = 1.dp.toPx()
        val unit = 0.9f * dp
        val stroke = CordStroke(4 * dp, StrokeCap.Butt)
        val path = Path()
        onDrawBehind {
            val at = to()
            if (!at.isSpecified) return@onDrawBehind
            val cx = camera.x.toPx()
            val cy = camera.y.toPx()
            val far = size.width - Side.toPx()
            // The plug's seat, on the socket's rim, and where the cord goes into its tail.
            val seat = Offset(at.x + CoverSize.toPx() / 2 * 0.94f, at.y)
            val end = seat.x + (TAIL - 2) * unit
            val turn = cy + (at.y - cy) * 0.55f
            path.rewind()
            path.moveTo(cx, cy)
            path.cubicTo(cx, cy + (turn - cy) * 0.5f, far, turn - (turn - cy) * 0.6f, far, turn)
            path.cubicTo(far, turn + (at.y - turn) * 0.65f, end + (far - end) * 0.55f, at.y, end, at.y)
            drawPassing(path, WhiteCord, stroke)
            drawPlug(seat, WhiteCord, unit, seated = true)
        }
    }
}

@Composable
fun VaultScreen(graph: AppGraph, vault: VaultLock, back: () -> Unit, go: (String) -> Unit, start: Long? = null) {
    Gate(vault, back) { Opened(graph, back, go, start) }
}

/** One private person opens straight on their messages. With several, the list of them comes first. */
@Composable
private fun Opened(graph: AppGraph, back: () -> Unit, go: (String) -> Unit, start: Long?) {
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val messages by remember(graph) { graph.repository.messages(MessageBox.VAULT) }.collectAsStateWithLifecycle(null)
    val people = contacts.filter { it.tier == Tier.PRIVATE }
    var chosen by rememberSaveable { mutableStateOf(start) }
    val contact = people.singleOrNull() ?: people.firstOrNull { it.id == chosen }
    when {
        contact != null -> {
            val close = { if (people.size > 1) chosen = null else back() }
            BackHandler(people.size > 1, close)
            // Each has their own place in their own messages.
            key(contact.id) { Timeline(graph, contact, messages?.filter { it.contactId == contact.id }, close, go) }
        }
        people.isEmpty() -> Column(Modifier.fillMaxSize().background(LocalBoard.current.ground)) {
            TopBar(back)
            Empty("No private contact", "Add someone and choose Private to keep them in here.")
        }
        else -> People(people, messages.orEmpty(), back) { chosen = it }
    }
}

/** Everyone kept in here, whoever wrote last first. */
@Composable
private fun People(people: List<Contact>, messages: List<StoredMessage>, back: () -> Unit, open: (Long) -> Unit) {
    val board = LocalBoard.current
    RingFollows { 100_000f }
    // Newest first from the store.
    val latest = remember(messages) { messages.groupBy { it.contactId }.mapValues { it.value.first() } }
    val unread = remember(messages) { messages.filter { !it.read }.groupingBy { it.contactId }.eachCount() }
    Column(Modifier.fillMaxSize().background(board.ground)) {
        TopBar(back)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 20.dp)) {
            Text(
                "Private",
                Modifier.padding(start = Side, end = Side, top = 12.dp, bottom = 12.dp).semantics { heading() },
                style = MaterialTheme.typography.displayMedium,
                color = board.ink,
            )
            people.sortedWith(compareByDescending<Contact> { latest[it.id]?.time ?: 0L }.thenBy { it.id }).forEach { c ->
                val last = latest[c.id]
                val new = unread[c.id] ?: 0
                Row(
                    Modifier.fillMaxWidth().pressable(label = "Open messages") { open(c.id) }
                        .semantics(mergeDescendants = true) { if (new > 0) stateDescription = "$new unread" }
                        .padding(horizontal = Side, vertical = 12.dp),
                ) {
                    Face(c, 44.dp)
                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                        Row {
                            NameText(c.name, Modifier.weight(1f))
                            if (last != null) Time(stamp(last.time), Modifier.padding(start = 10.dp, top = 11.dp), strong = new > 0)
                        }
                        Text(
                            last?.line ?: "Nothing yet",
                            style = if (new > 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                            color = if (new > 0) board.ink else board.sub,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Timeline(graph: AppGraph, contact: Contact, messages: List<StoredMessage>?, back: () -> Unit, go: (String) -> Unit) {
    LaunchedEffect(messages?.size) { if (messages?.any { !it.read } == true) graph.repository.markRead(MessageBox.VAULT, contact.id) }
    val board = LocalBoard.current
    val lanes = remember(contact.aura) { singleLane(contact.aura.cord) }
    val usual = remember(messages) { usualApps(messages.orEmpty())[messages?.firstOrNull()?.contactId] }
    val answerable by graph.chats.answerable.collectAsStateWithLifecycle()
    val answering = messages.orEmpty().filter { !it.mine && it.chat in answerable }.distinctBy { it.chat }
    // The chat with just them, unless there is none. Once he has touched the field or a chat, nothing but his own tap changes it.
    var held by remember { mutableStateOf<StoredMessage?>(null) }
    var touched by remember { mutableStateOf(false) }
    val alone = answering.firstOrNull { it.groupName == null }.takeIf { !touched && held?.groupName != null }
    val here = alone ?: answering.firstOrNull { it.chat == held?.chat } ?: held ?: answering.firstOrNull { it.groupName == null } ?: answering.firstOrNull()
    LaunchedEffect(here) { held = here }
    var erasing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(board.ground).lanePage(lanes, LocalCamera.current, drop = 40.dp).imePadding()) {
            TopBar(back) { PlateButton("Edit", tone = ButtonTone.TEXT) { go(Routes.editor(contact.id)) } }
            Who(lanes, contact)
            val list = messages ?: return@Column
            if (list.isEmpty()) {
                Box(Modifier.padding(start = Lanes.Single - Side)) {
                    Empty("Nothing yet", "When they write, it is taken out of your notifications and kept here.")
                }
                return@Column
            }
            // Newest first from the store; reverseLayout puts the newest at the bottom.
            val scroll = rememberLazyListState()
            // What he has just sent comes into view.
            LaunchedEffect(list.first().id) { if (list.first().mine) scroll.scrollToItem(0) }
            LazyColumn(
                // Laid out from the bottom, so "forward" is upwards.
                Modifier.weight(1f).fillMaxWidth().then(if (here == null) Modifier.navigationBarsPadding() else Modifier).dissolve({ scroll.canScrollForward }, { scroll.canScrollBackward }),
                state = scroll,
                contentPadding = PaddingValues(bottom = 20.dp),
                reverseLayout = true,
                // A few messages start under the name; a long run opens at the newest.
                verticalArrangement = Arrangement.Top,
            ) {
                // Under the newest, where the reading ends.
                item(key = "erase") {
                    LaneRow(lanes) { PlateButton("Erase messages", Modifier.offset(x = -TextReach).padding(top = 12.dp), ButtonTone.TEXT) { erasing = true } }
                }
                items(list.size, key = { list[it].id }) { i ->
                    val m = list[i]
                    val older = list.getOrNull(i + 1)
                    Column {
                        if (older == null || dayOf(older.time) != dayOf(m.time)) {
                            LaneRow(lanes) {
                                Heading(dayLabel(dayOf(m.time)), Modifier.padding(top = 20.dp, bottom = 4.dp, end = Side))
                            }
                        }
                        // Straight after a group, words that were only between the two of them say so.
                        Message(lanes, m, where = m.groupName?.let { contact.whereInGroup(it, m) } ?: contact.name.takeIf { older?.groupName != null }, app = m.packageName.takeIf { it != usual }) { graph.chats.open(m.notificationKey, m.packageName) }
                    }
                }
            }
            if (here != null) AnswerBar(
                graph, answering, here, contact.name,
                Modifier.onFocusChanged { if (it.hasFocus) touched = true }
                    .background(board.ground).navigationBarsPadding().padding(start = Side, end = Side, top = 8.dp, bottom = 16.dp),
            ) {
                held = it
                touched = true
            }
        }
        Confirm(erasing, "Erase their messages?", "Everything saved from them is deleted from this phone.", "Erase", {
            erasing = false
            scope.launch(NonCancellable) { graph.repository.clear(MessageBox.VAULT, contact.id) }
        }) { erasing = false }
    }
}

/** Their name, with the cord plugged into it. */
@Composable
private fun Who(lanes: Lanes, contact: Contact) {
    val style = MaterialTheme.typography.displayMedium
    val line = with(LocalDensity.current) { style.lineHeight.toDp() }
    LaneRow(
        lanes,
        // Low enough for the cord to come round under Back.
        Modifier.padding(top = 64.dp, bottom = 12.dp),
        stop = 0,
        stopAt = line / 2 + 2.dp,
        faceSize = 44.dp,
        face = { Face(contact, 44.dp) },
    ) {
        NameText(contact.name, Modifier.fillMaxWidth().padding(end = Side).semantics { heading() }, style = style)
    }
}

/** The group, and who wrote when that was somebody else: a hidden group keeps what others said too. */
private fun Contact.whereInGroup(group: String, m: StoredMessage): String {
    val names = (handles.filter { it.type == HandleType.NAME || it.type == HandleType.USERNAME }.map { it.value } + name)
        .map { TextCleaner.key(it.removePrefix("@")) }
    return if (m.mine || kind == ContactKind.GROUP || TextCleaner.key(m.senderName) in names) group else "${m.senderName} in $group"
}

@Composable
private fun Message(lanes: Lanes, m: StoredMessage, where: String?, app: String?, onOpen: () -> Unit) {
    val top = 10.dp
    // The one page that is only for reading, so its words are larger than elsewhere.
    val type = MaterialTheme.typography.bodyLarge.copy(fontSize = 22.sp, lineHeight = 30.sp)
    val stopAt = top + with(LocalDensity.current) { type.lineHeight.toDp() } / 2
    LaneRow(lanes, stop = 0, stopAt = stopAt) {
        Column(Modifier.fillMaxWidth().pressable(label = "Open chat", onClick = onOpen).padding(end = Side, top = top, bottom = top)) {
            if (where != null) Text(where, style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink)
            Text(if (m.mine) m.line else m.text, style = type, color = if (m.mine) LocalBoard.current.sub else LocalBoard.current.ink)
            Row(Modifier.padding(top = 4.dp)) {
                Time(clock(m.time))
                if (app != null) Time(appLabel(app), Modifier.padding(start = 12.dp))
            }
        }
    }
}
