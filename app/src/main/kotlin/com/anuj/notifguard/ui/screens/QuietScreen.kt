package com.anuj.notifguard.ui.screens

import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.ui.standing
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.data.SeenSender
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.AppWay
import com.anuj.notifguard.data.Box as MessageBox
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.appLabel
import com.anuj.notifguard.ui.components.AppIcon
import com.anuj.notifguard.ui.components.appColour
import com.anuj.notifguard.ui.components.BarFade
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.NameText
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TextReach
import com.anuj.notifguard.ui.components.Time
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.dissolve
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.discreet
import com.anuj.notifguard.ui.stamp
import com.anuj.notifguard.ui.theme.Board
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.Paint
import com.anuj.notifguard.ui.theme.Rubber
import com.anuj.notifguard.ui.theme.Steel
import com.anuj.notifguard.ui.theme.SteelDark
import com.anuj.notifguard.ui.theme.moving
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What "Clear all" took out, kept while it can still be put back. Outlives a turn of the phone, not the page. */
class ClearedQuiet : ViewModel() {
    var messages by mutableStateOf(emptyList<StoredMessage>())
        private set

    fun clear(repository: GuardRepository) {
        viewModelScope.launch(NonCancellable) {
            val all = repository.messages(MessageBox.QUIET).first()
            repository.clear(MessageBox.QUIET)
            messages = messages + all
        }
    }

    /** Only adds, so whatever has arrived since is left as it is. Oldest first, to keep the order of equal times. */
    fun undo(repository: GuardRepository) {
        val back = messages.sortedBy { it.id }
        forget()
        viewModelScope.launch(NonCancellable) { repository.addMessages(back) }
    }

    fun forget() {
        messages = emptyList()
    }
}

private class QuietChat(val title: String, /** Newest first. */ val messages: List<StoredMessage>) {
    fun fresh(new: Set<Long>) = messages.count { !it.read || it.id in new }
}

private class QuietApp(val packageName: String, val chats: List<QuietChat>, new: Set<Long>) {
    val count = chats.sumOf { it.messages.size }
    val fresh = chats.sumOf { it.fresh(new) }
    val newest = chats.first().messages.first()
}

/** [messages] arrive newest first, so apps and the chats in them come out newest first too, apps with something new before the rest. */
private fun byApp(messages: List<StoredMessage>, new: Set<Long>) = messages.groupBy { it.packageName }.map { (app, all) ->
    QuietApp(app, all.groupBy { it.groupName ?: it.senderName }.map { (title, chat) -> QuietChat(title, chat) }, new)
}.sortedBy { it.fresh == 0 }

private fun held(count: Int, cleared: Boolean) = when (count) {
    0 -> if (cleared) "Nothing held back" else "Nothing held back yet"
    1 -> "1 message held back"
    else -> "$count messages held back"
}

private fun messages(count: Int) = if (count == 1) "1 message" else "$count messages"

private fun newMessages(count: Int) = if (count == 1) "1 new message" else "$count new messages"

// The box the cards stand in. Its outer edge is the page's margin.
private val Wall = 8.dp
/** How far a card in the box stands in from the margin. */
private val Rest = Side + 12.dp
/** Each card covers this much of the foot of the one behind it. */
private val Overlap = 16.dp
/** What shows of the black inside, above and below a card lifted out. */
private val Gap = 10.dp
private val CardCorner = 10.dp
/** Text keeps this far from the margin, so it doesn't move when its card is lifted. */
private val CardText = 26.dp
private val CardTop = RoundedCornerShape(topStart = CardCorner, topEnd = CardCorner)
/** One unit of the drawing of the box, at the size its front is here. */
private val FrontUnit = 2.8.dp

/** A card is paper on either board, so what stands on it is coloured for paper. */
private val PaperBoard = Board(Paint, Steel, Quiet, Rubber, Color(0xFF3A4145), Paint, true)

@Composable
private fun OnPaper(content: @Composable () -> Unit) = CompositionLocalProvider(LocalBoard provides PaperBoard, content = content)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuietScreen(graph: AppGraph, back: () -> Unit, go: (String) -> Unit) {
    val saved by graph.repository.contacts.collectAsStateWithLifecycle()
    val contacts = standing(saved)
    val stored by remember(graph) { graph.repository.messages(MessageBox.QUIET) }.collectAsStateWithLifecycle(null)
    val cleared = viewModel { ClearedQuiet() }
    val seen by remember(graph) { graph.repository.seenSenders() }.collectAsStateWithLifecycle(emptyList())
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    // The apps sent to the shade from here, which go on saying so.
    var moved by rememberSaveable { mutableStateOf(emptySet<String>()) }
    val scope = rememberCoroutineScope()
    // Opening the box reads it, but what was new stays marked until he leaves.
    var fresh by rememberSaveable { mutableStateOf(emptySet<Long>()) }
    val apps = remember(stored, contacts, fresh) { byApp(discreet(stored.orEmpty(), contacts), fresh) }
    val linked = viewModel { LinkedChats() }
    // One app open at a time, and one chat in it.
    var openApp by rememberSaveable { mutableStateOf("") }
    var openChat by rememberSaveable { mutableStateOf("") }
    val openAt = apps.indexOfFirst { it.packageName == openApp }
    val list = rememberLazyListState()
    val board = LocalBoard.current
    val catchUp = remember(stored, contacts, fresh) { waiting(stored.orEmpty().filter { !it.read || it.id in fresh }, contacts) }
    var catching by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(stored) {
        val new = stored?.filter { !it.read }.orEmpty()
        if (new.isNotEmpty()) {
            fresh = fresh + new.map { it.id }
            graph.repository.markRead(MessageBox.QUIET)
        }
    }

    fun toggle(at: Int) {
        val app = apps[at].packageName
        val first = list.firstVisibleItemIndex
        // Row 0 is the head, and everything above an open app is closed, so app n opens at row n + 1.
        // Without this, closing rows from under the finger would throw the page somewhere else.
        if (first > at + 1 || (openAt in 0 until at && first > openAt + 1)) list.requestScrollToItem(at + 1)
        openApp = if (app == openApp) "" else app
        // With only one chat in it there is nothing to choose.
        openChat = apps[at].chats.singleOrNull()?.takeIf { openApp == app }?.let { "$app/${it.title}" }.orEmpty()
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(back) {
            if (apps.isNotEmpty()) PlateButton("Clear all", tone = ButtonTone.TEXT) { cleared.clear(graph.repository) }
        }
        LazyColumn(
            Modifier
                .weight(1f)
                .then(if (cleared.messages.isEmpty()) Modifier.navigationBarsPadding() else Modifier)
                // An open app's name holds the top of the page, and mustn't fade there.
                .dissolve(
                    top = { list.canScrollBackward && !(openAt >= 0 && list.firstVisibleItemIndex > openAt) },
                    bottom = { list.canScrollForward },
                ),
            list,
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            if (stored == null) return@LazyColumn
            item(key = "head") {
                Column {
                    Column(Modifier.padding(start = Side, end = Side, bottom = 20.dp)) {
                        Text("Quiet box", Modifier.semantics { heading() }, style = MaterialTheme.typography.displayMedium, color = board.ink)
                        val total = apps.sumOf { it.count }
                        val new = apps.sumOf { it.fresh }
                        Note(if (new > 0) "$new new, $total held" else held(total, cleared.messages.isNotEmpty()), Modifier.padding(top = 4.dp))
                        CatchUpWords(catchUp) { catching = true }
                        if (apps.isEmpty()) {
                            // The drawing is a tenth in from its own edge; this lines the box up with the words.
                            Canvas(Modifier.padding(top = 20.dp).offset((-20).dp).size(200.dp)) { quietBoxArt(empty = true) }
                            Note("When someone else writes, it waits here without a sound.", Modifier.padding(top = 20.dp))
                        }
                    }
                    if (apps.isNotEmpty()) Spacer(Modifier.fillMaxWidth().overlapped().height(Overlap + 20.dp).boxBack())
                }
            }
            apps.forEachIndexed { at, app ->
                val open = at == openAt
                val key = app.packageName
                if (!open) item(key = key) {
                    val tab = appColour(key) ?: Quiet
                    OnPaper { AppCard(app, moved().overlapped().standing(tab)) { toggle(at) } }
                }
                else {
                    stickyHeader(key = key) {
                        OnPaper { LiftedCard(app, board.ground, Modifier.fadeBelow { list.firstVisibleItemIndex > at + 1 }) { toggle(at) } }
                    }
                    app.chats.forEach { chat ->
                        val id = "$key/${chat.title}"
                        val all = openChat == id
                        item(key = id) {
                            OnPaper {
                                ChatHead(chat, chat.fresh(fresh), all, moved().lifted(), toggle = { openChat = if (all) "" else id }) {
                                    graph.chats.open(chat.messages.first().notificationKey, key)
                                    seen.of(key, chat)?.let { scope.launch(NonCancellable) { graph.repository.habits.signal(it, false, chat.messages.first().time) } }
                                }
                            }
                        }
                        if (all) items(chat.messages.drop(1), key = { "$key#${it.id}" }) {
                            OnPaper { Earlier(it, moved().lifted()) }
                        }
                        val sender = seen.of(key, chat)
                        // Somebody private's chat shows what it always did: only once opened, and the way into the editor.
                        val private = sender?.isPrivate(contacts) == true
                        if (sender != null && (all || !private)) item(key = "$id/let") {
                            OnPaper {
                                val owner = contacts.firstOrNull { c ->
                                    // Never somebody private: this box is open to anyone who holds the phone.
                                    c.tier == Tier.PICKED && (c.kind == ContactKind.GROUP) == sender.isGroup && sender.handles.any { it in c.handles }
                                }
                                val done = linked.done[sender.id]
                                val under = moved().lifted().fillMaxWidth().padding(horizontal = Side + CardText - TextReach)
                                if (done != null && owner?.enabled == true) {
                                    val who = if (done.before != null) done.name else if (sender.isGroup) "This group" else "They"
                                    LinkedNote("$who can reach you now", { linked.undo(graph.repository, done) }, under)
                                } else if (owner == null && !private) {
                                    LinkChat(sender, contacts, settings, under) { linked.link(graph.repository, sender, it) }
                                } else LetThrough(sender, owner, moved().lifted()) {
                                    if (owner == null) go(Routes.editorWith(sender.id))
                                    else scope.launch(NonCancellable) { saved.firstOrNull { it.id == owner.id }?.let { graph.repository.saveContact(it.turned(true, System.currentTimeMillis())) } }
                                }
                            }
                        }
                    }
                    item(key = "$key/end") {
                        // The card ends 20 dp under its last line. A chat's head brings 8 of that itself, earlier messages none.
                        val last = app.chats.last()
                        val opened = openChat == "$key/${last.title}"
                        val let = seen.of(key, last)?.let { opened || !it.isPrivate(contacts) } == true
                        val own = if (let || opened && last.messages.size > 1) 0.dp else 8.dp
                        val way = settings.way(key)
                        OnPaper {
                            Column(moved().fillMaxWidth().overlapped().liftedFoot().padding(horizontal = Side)) {
                                Spacer(Modifier.height(20.dp - own))
                                if (way == AppWay.QUIET || way == AppWay.SHADE && key in moved) {
                                    ShadeLine(
                                        appLabel(key), done = way == AppWay.SHADE,
                                        undo = {
                                            moved = moved - key
                                            scope.launch(NonCancellable) { graph.repository.updateSettings { it.with(key, AppWay.QUIET) } }
                                        },
                                    ) {
                                        moved = moved + key
                                        scope.launch(NonCancellable) { graph.repository.updateSettings { it.with(key, AppWay.SHADE) } }
                                    }
                                }
                                Spacer(Modifier.height(Gap + Overlap))
                            }
                        }
                    }
                }
            }
            if (apps.isNotEmpty()) item(key = "front") { BoxFront() }
        }
        UndoBar(cleared, discreet(cleared.messages, contacts).size) { cleared.undo(graph.repository) }
    }
    CatchUpSheet(graph, catching, catchUp, { catching = false })
}

/** A row that answers a tap by moving to its new place. */
@Composable
private fun LazyItemScope.moved() = Modifier.animateItem(moving(tween(160)), moving(spring(0.9f, 500f)), moving(tween(90)))

/** Reports itself [Overlap] shorter than it draws, so that what comes next stands in front of its foot. */
private fun Modifier.overlapped() = layout { measurable, constraints ->
    val placed = measurable.measure(constraints)
    layout(placed.width, (placed.height - Overlap.roundToPx()).coerceAtLeast(0)) { placed.place(0, 0) }
}

/** The steel sides from [from] down, and the black between them. */
private fun DrawScope.inside(from: Float) {
    val edge = Side.toPx()
    val wall = Wall.toPx()
    drawRect(SteelDark, Offset(edge, from), Size(size.width - edge * 2, size.height - from))
    drawRect(Rubber, Offset(edge + wall, from), Size(size.width - (edge + wall) * 2, size.height - from))
}

/** The far rim of the box, seen over what is in it. */
private fun Modifier.boxBack() = drawBehind {
    val edge = Side.toPx()
    val wall = Wall.toPx()
    val lip = 3.dp.toPx()
    val corner = CornerRadius(12.dp.toPx())
    val width = size.width - edge * 2
    // Past its foot, so the rim's corners don't notch the sides: the first card paints over the rest.
    val height = size.height + corner.y
    drawRoundRect(Steel, Offset(edge, 0f), Size(width, height), corner)
    drawRoundRect(SteelDark, Offset(edge, lip), Size(width, height - lip), corner)
    drawRoundRect(Rubber, Offset(edge + wall, wall), Size(width - wall * 2, height - wall), CornerRadius(5.dp.toPx()))
}

/** A card with [tab] along its top edge only. */
private fun DrawScope.paper(tab: Color, left: Float, top: Float, card: Size) {
    val corner = CornerRadius(CardCorner.toPx())
    drawRoundRect(Paint, Offset(left, top), card, corner)
    val band = 4.dp.toPx()
    clipRect(bottom = top + CardCorner.toPx() + band) {
        drawRoundRect(tab, Offset(left, top), card, corner)
        drawRoundRect(Paint, Offset(left, top + band), card, corner)
    }
}

/** A card standing in the box. Its top is drawn over the foot of the one behind, with the shadow that tells them apart. */
private fun Modifier.standing(tab: Color) = drawBehind {
    // Above this the card behind has drawn the box already, and shows past these corners.
    inside(Overlap.toPx())
    val left = Rest.toPx()
    val corner = CornerRadius(CardCorner.toPx())
    val card = Size(size.width - left * 2, size.height)
    drawRoundRect(Quiet, Offset(left, -2.dp.toPx()), card, corner)
    // Its app's colour along the top, as on an index card.
    paper(tab, left, 0f, card)
}

/** Part of the card that is out of the box: wider than those in it, over the sides. */
private fun Modifier.lifted() = drawBehind {
    inside(0f)
    val left = Side.toPx()
    drawRect(Paint, Offset(left, 0f), Size(size.width - left * 2, size.height))
}

/** The foot of the lifted card, and the black again before the next one. */
private fun Modifier.liftedFoot() = drawBehind {
    inside(0f)
    val left = Side.toPx()
    val corner = CornerRadius(CardCorner.toPx())
    val foot = size.height - (Gap + Overlap).toPx()
    val card = Size(size.width - left * 2, foot + corner.y)
    clipRect {
        drawRoundRect(Quiet, Offset(left, 4.dp.toPx() - corner.y), card, corner)
        drawRoundRect(Paint, Offset(left, -corner.y), card, corner)
    }
}

/** The front of the box, standing before the last card. */
@Composable
private fun BoxFront() = Spacer(
    Modifier.fillMaxWidth().height(FrontUnit * 35).drawBehind {
        val left = Side.toPx()
        val width = size.width - left * 2
        // The last card goes on down behind the front, which only shades it.
        drawRect(Quiet, Offset(left + Wall.toPx(), -2.dp.toPx()), Size(width - Wall.toPx() * 2, 14.dp.toPx()))
        boxFront(left, 0f, width, size.height, FrontUnit.toPx())
    },
)

/** The fade under a name held at the top of the page, once its chats run beneath it. */
@Composable
private fun Modifier.fadeBelow(shown: () -> Boolean): Modifier = drawWithCache {
    val fade = Brush.verticalGradient(listOf(Paint, Paint.copy(alpha = 0f)), size.height, size.height + BarFade.toPx())
    val left = Side.toPx()
    onDrawWithContent {
        drawContent()
        if (shown()) drawRect(fade, Offset(left, size.height), Size(size.width - left * 2, BarFade.toPx()))
    }
}

private fun line(m: StoredMessage, who: String?) = if (who == null) m.text else "$who: ${m.text}"

/** One app's card in the box: who, the newest line and how many are waiting. */
@Composable
private fun AppCard(app: QuietApp, modifier: Modifier, toggle: () -> Unit) {
    Box(modifier.fillMaxWidth().padding(horizontal = Rest).clip(CardTop).pressable(label = "Show more", onClick = toggle)) {
        val text = CardText - (Rest - Side)
        AppFace(app, false, Modifier.padding(start = text, end = text, top = 12.dp, bottom = 12.dp + Overlap))
    }
}

/**
 * The open app's card, drawn out of the box: it widens over the sides as it comes. It heads its chats and stays at the
 * top while they scroll.
 */
@Composable
private fun LiftedCard(app: QuietApp, ground: Color, modifier: Modifier, toggle: () -> Unit) {
    val tab = appColour(app.packageName) ?: Quiet
    val rise = remember { Animatable(0f) }
    val spec = moving(spring<Float>(0.8f, 500f))
    LaunchedEffect(Unit) { rise.animateTo(1f, spec) }
    Box(
        modifier
            .fillMaxWidth()
            .drawBehind {
                // Opaque all over: the chats pass beneath it.
                drawRect(ground)
                inside(0f)
                val left = lerp(Rest, Side, rise.value).toPx()
                val top = Gap.toPx()
                val corner = CornerRadius(CardCorner.toPx())
                val card = Size(size.width - left * 2, size.height - top + corner.y)
                clipRect {
                    drawRoundRect(Quiet, Offset(left, top - 2.dp.toPx()), card, corner)
                    paper(tab, left, top, card)
                }
            }
            .padding(start = Side, end = Side, top = Gap)
            .clip(CardTop)
            .pressable(label = "Show less", onClick = toggle),
    ) {
        AppFace(app, true, Modifier.padding(start = CardText, end = CardText, top = 12.dp, bottom = 8.dp))
    }
}

/** 4 dp from name to line, and how many as a large figure on the name's line. Open, the line gives way to the chats. */
@Composable
private fun AppFace(app: QuietApp, open: Boolean, modifier: Modifier) {
    val board = LocalBoard.current
    val name = appLabel(app.packageName)
    val newest = app.newest
    Row(modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f).alignByBaseline()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app.packageName, name, size = 28.dp)
                Spacer(Modifier.width(12.dp))
                NameText(name, Modifier.weight(1f))
            }
            if (!open) Text(
                // "Swiggy: ..." under Swiggy says nothing.
                line(newest, newest.senderName.takeIf { it != name }),
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = if (app.fresh > 0) board.ink else board.sub,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(
            Modifier
                .padding(start = 16.dp)
                .alignByBaseline()
                .clearAndSetSemantics { contentDescription = if (app.fresh > 0) newMessages(app.fresh) else messages(app.count) },
            horizontalAlignment = Alignment.End,
        ) {
            Text("${if (app.fresh > 0) app.fresh else app.count}", style = MaterialTheme.typography.displayMedium, color = board.ink, maxLines = 1)
            if (app.fresh > 0) Text("new", style = MaterialTheme.typography.bodySmall, color = board.sub)
        }
    }
}

/** At the foot of an open card: this app can stop coming to the box. What is already held stays. */
@Composable
private fun ShadeLine(app: String, done: Boolean, undo: () -> Unit, move: () -> Unit) {
    if (done) Row(Modifier.padding(start = CardText, end = CardText - TextReach, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Note("Now goes to the shade", Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
        PlateButton("Undo", tone = ButtonTone.TEXT, onClick = undo)
    } else PlateButton(
        "Move $app to the shade",
        Modifier.padding(start = CardText - TextReach, end = CardText - TextReach, top = 12.dp),
        ButtonTone.TEXT,
        onClick = move,
    )
}

/**
 * Who, when and how many on one line; the last thing they said and the way into the chat on the next. Tapped, it
 * shows the rest of what they sent.
 */
@Composable
private fun ChatHead(chat: QuietChat, fresh: Int, all: Boolean, modifier: Modifier, toggle: () -> Unit, openChat: () -> Unit) {
    val board = LocalBoard.current
    val newest = chat.messages.first()
    val count = chat.messages.size
    val large = LocalDensity.current.fontScale > 1.15f
    val body = MaterialTheme.typography.bodyLarge
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = Side)
            .remindable(newest)
            .pressable(label = if (all) "Show less" else "Show more", onClick = toggle)
            .padding(start = CardText, end = CardText, top = 20.dp, bottom = 8.dp),
    ) {
        Row {
            Row(Modifier.weight(1f).alignByBaseline()) {
                NameText(chat.title, Modifier.weight(1f, fill = false).alignByBaseline(), MaterialTheme.typography.titleLarge)
                if (!large) Time(stamp(newest.time), Modifier.padding(start = 12.dp).alignByBaseline())
            }
            Text(
                if (fresh > 0) "$fresh new" else "$count",
                Modifier.padding(start = 16.dp).alignByBaseline().clearAndSetSemantics { contentDescription = if (fresh > 0) newMessages(fresh) else messages(count) },
                style = MaterialTheme.typography.titleLarge,
                color = board.ink,
                maxLines = 1,
            )
        }
        Row(Modifier.padding(top = 4.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    line(newest, newest.senderName.takeIf { newest.groupName != null }),
                    style = body,
                    color = board.ink,
                    maxLines = if (all) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (large) Time(stamp(newest.time), Modifier.padding(top = 4.dp))
            }
            // Its words sit on the first line; its 48 dp reach into the space above and below.
            PlateButton(
                "Open chat",
                Modifier
                    .padding(start = 12.dp - TextReach)
                    .offset(x = TextReach)
                    .height(with(LocalDensity.current) { body.lineHeight.toDp() })
                    .wrapContentHeight(unbounded = true),
                ButtonTone.TEXT,
                onClick = openChat,
            )
        }
    }
}

@Composable
private fun Earlier(m: StoredMessage, modifier: Modifier) {
    val board = LocalBoard.current
    val large = LocalDensity.current.fontScale > 1.15f
    Row(modifier.fillMaxWidth().remindable(m).padding(start = Side + CardText, end = Side + CardText, top = 12.dp)) {
        Column(Modifier.weight(1f).alignByBaseline()) {
            Text(line(m, m.senderName.takeIf { m.groupName != null }), style = MaterialTheme.typography.bodyLarge, color = board.ink)
            if (large) Time(stamp(m.time), Modifier.padding(top = 4.dp))
        }
        if (!large) Time(stamp(m.time), Modifier.padding(start = 12.dp).alignByBaseline())
    }
}

/** Whoever wrote this chat, as the editor can link them. A shop or an app that only posts news is not among them. */
private fun List<SeenSender>.of(app: String, chat: QuietChat) = wrote(app, chat.title, chat.messages.first().groupName != null)

/** Under an open chat: the way out of the box for good. */
@Composable
private fun LetThrough(sender: SeenSender, owner: Contact?, modifier: Modifier, go: () -> Unit) {
    Column(modifier.fillMaxWidth().padding(start = Side + CardText, end = Side + CardText, top = 12.dp)) {
        if (owner?.enabled == true) Note(if (sender.isGroup) "This group can reach you now" else "They can reach you now", Modifier.padding(vertical = 8.dp))
        else PlateButton(if (owner != null) "Switch ${owner.name} back on" else if (sender.isGroup) "Let this group reach you" else "Let them reach you", tone = ButtonTone.FLAT, onClick = go)
    }
}

/** In place of asking first: it is done, and for a few seconds it can be taken back, under his thumb. */
@Composable
private fun UndoBar(cleared: ClearedQuiet, count: Int, undo: () -> Unit) {
    val board = LocalBoard.current
    // A screen reader needs longer to reach the button.
    val wait = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(UNDO_MILLIS, containsText = true, containsControls = true)
        ?: UNDO_MILLIS
    LaunchedEffect(cleared.messages) {
        if (cleared.messages.isEmpty()) return@LaunchedEffect
        delay(wait)
        cleared.forget()
    }
    // Held so the bar still says it while it leaves.
    val said = remember { intArrayOf(0) }
    if (count > 0) said[0] = count
    AnimatedVisibility(
        cleared.messages.isNotEmpty(),
        enter = slideInVertically(moving(tween(200))) { it },
        exit = slideOutVertically(moving(tween(160))) { it },
    ) {
        Row(
            Modifier.fillMaxWidth().background(board.low).navigationBarsPadding().padding(horizontal = Side, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${messages(said[0])} cleared",
                Modifier.weight(1f).padding(end = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.titleMedium,
                color = board.ink,
            )
            PlateButton("Undo", onClick = undo)
        }
    }
}

private const val UNDO_MILLIS = 5_000L
