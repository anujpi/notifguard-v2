package com.anuj.notifguard.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.appLabel
import com.anuj.notifguard.ui.components.AppIcon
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
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.moving
import kotlin.math.roundToInt
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What "Clear all" took out, kept while it can still be put back. Outlives a turn of the phone, not the page. */
class ClearedQuiet : ViewModel() {
    var messages by mutableStateOf(emptyList<StoredMessage>())
        private set

    fun clear(repository: GuardRepository) {
        viewModelScope.launch(NonCancellable) {
            val all = repository.messages(Box.QUIET).first()
            repository.clear(Box.QUIET)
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

private class QuietChat(val title: String, /** Newest first. */ val messages: List<StoredMessage>)

private class QuietApp(val packageName: String, val chats: List<QuietChat>) {
    val count = chats.sumOf { it.messages.size }
    val newest = chats.first().messages.first()
}

/** [messages] arrive newest first, so apps and the chats in them come out newest first too. */
private fun byApp(messages: List<StoredMessage>) = messages.groupBy { it.packageName }.map { (app, all) ->
    QuietApp(app, all.groupBy { it.groupName ?: it.senderName }.map { (title, chat) -> QuietChat(title, chat) })
}

private fun held(count: Int, cleared: Boolean) = when (count) {
    0 -> if (cleared) "Nothing held back" else "Nothing held back yet"
    1 -> "1 message held back"
    else -> "$count messages held back"
}

private fun messages(count: Int) = if (count == 1) "1 message" else "$count messages"

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuietScreen(graph: AppGraph, back: () -> Unit) {
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val stored by remember(graph) { graph.repository.messages(Box.QUIET) }.collectAsStateWithLifecycle(null)
    val cleared = viewModel { ClearedQuiet() }
    val apps = remember(stored, contacts) { byApp(discreet(stored.orEmpty(), contacts)) }
    // One app open at a time, and one chat in it.
    var openApp by rememberSaveable { mutableStateOf("") }
    var openChat by rememberSaveable { mutableStateOf("") }
    val openAt = apps.indexOfFirst { it.packageName == openApp }
    val list = rememberLazyListState()
    val board = LocalBoard.current
    LaunchedEffect(stored?.size) {
        if (stored?.any { !it.read } == true) graph.repository.markRead(Box.QUIET)
    }

    fun toggle(at: Int) {
        val app = apps[at].packageName
        val first = list.firstVisibleItemIndex
        // Row 0 is the head, and everything above an open app is closed, so app n opens at row n + 1.
        // Without this, closing rows from under the finger would throw the page somewhere else.
        if (first > at + 1 || (openAt in 0 until at && first > openAt + 1)) list.requestScrollToItem(at + 1)
        openApp = if (app == openApp) "" else app
        openChat = ""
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
                Column(Modifier.padding(start = Side, end = Side, bottom = 20.dp)) {
                    Text(
                        held(apps.sumOf { it.count }, cleared.messages.isNotEmpty()),
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.displayMedium.copy(lineBreak = LineBreak.Heading),
                        color = board.ink,
                        minLines = if (apps.isEmpty()) 1 else 2,
                    )
                    if (apps.isEmpty()) {
                        // The drawing is a tenth in from its own edge; this lines the box up with the words.
                        Canvas(Modifier.padding(top = 20.dp).offset((-20).dp).size(200.dp)) { quietBoxArt(empty = true) }
                        Note("When someone else writes, it waits here without a sound.", Modifier.padding(top = 20.dp))
                    }
                }
            }
            apps.forEachIndexed { at, app ->
                val open = at == openAt
                val key = app.packageName
                if (!open) item(key = key) { AppRow(app, false, moved()) { toggle(at) } }
                else {
                    stickyHeader(key = key) {
                        AppRow(app, true, Modifier.fadeBelow { list.firstVisibleItemIndex > at + 1 }) { toggle(at) }
                    }
                    app.chats.forEach { chat ->
                        val id = "$key/${chat.title}"
                        val all = openChat == id
                        item(key = id) {
                            ChatHead(chat, all, moved(), toggle = { openChat = if (all) "" else id }) {
                                graph.chats.open(chat.messages.first().notificationKey, key)
                            }
                        }
                        if (all) items(chat.messages.drop(1), key = { "$key#${it.id}" }) { Earlier(it, moved()) }
                    }
                    item(key = "$key/end") {
                        // The panel ends 20 dp under its last line. A chat's head brings 8 of that itself, earlier messages none.
                        val last = app.chats.last()
                        val own = if (openChat == "$key/${last.title}" && last.messages.size > 1) 0.dp else 8.dp
                        Column(moved().fillMaxWidth()) {
                            Spacer(Modifier.fillMaxWidth().height(20.dp - own).background(board.low))
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
        UndoBar(cleared, discreet(cleared.messages, contacts).size) { cleared.undo(graph.repository) }
    }
}

/** A row that answers a tap by moving to its new place. */
@Composable
private fun LazyItemScope.moved() = Modifier.animateItem(moving(tween(160)), moving(spring(0.9f, 500f)), moving(tween(90)))

/** The fade under a name held at the top of the page, once its chats run beneath it. */
@Composable
private fun Modifier.fadeBelow(shown: () -> Boolean): Modifier {
    val low = LocalBoard.current.low
    return drawWithCache {
        val fade = Brush.verticalGradient(listOf(low, low.copy(alpha = 0f)), size.height, size.height + BarFade.toPx())
        onDrawWithContent {
            drawContent()
            if (shown()) drawRect(fade, Offset(0f, size.height), Size(size.width, BarFade.toPx()))
        }
    }
}

private fun line(m: StoredMessage, who: String?) = if (who == null) m.text else "$who: ${m.text}"

/**
 * One app, set like a person on Home: 4 dp from name to line and 28 to the next name. Where Home has sockets
 * stands how many are waiting. Open, it heads a sunk panel of its chats and stays at the top while they scroll.
 */
@Composable
private fun AppRow(app: QuietApp, open: Boolean, modifier: Modifier, toggle: () -> Unit) {
    val board = LocalBoard.current
    val name = appLabel(app.packageName)
    val newest = app.newest
    val figure = MaterialTheme.typography.displayMedium
    Row(
        modifier
            .fillMaxWidth()
            .background(if (open) board.low else board.ground)
            .pressable(label = if (open) "Show less" else "Show more", onClick = toggle)
            .padding(start = Side, end = Side, top = 8.dp, bottom = if (open) 8.dp else 20.dp),
    ) {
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
                color = board.sub,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            "${app.count}",
            Modifier
                .padding(start = 16.dp)
                .alignByBaseline()
                .clearAndSetSemantics { contentDescription = messages(app.count) },
            style = figure,
            color = board.ink,
            maxLines = 1,
        )
    }
}

/**
 * Who, when and how many on one line; the last thing they said and the way into the chat on the next. Tapped, it
 * shows the rest of what they sent.
 */
@Composable
private fun ChatHead(chat: QuietChat, all: Boolean, modifier: Modifier, toggle: () -> Unit, openChat: () -> Unit) {
    val board = LocalBoard.current
    val newest = chat.messages.first()
    val count = chat.messages.size
    val large = LocalDensity.current.fontScale > 1.15f
    val body = MaterialTheme.typography.bodyLarge
    Column(
        modifier
            .fillMaxWidth()
            .background(board.low)
            .pressable(label = if (all) "Show less" else "Show more", onClick = toggle)
            .padding(start = Side, end = Side, top = 20.dp, bottom = 8.dp),
    ) {
        Row {
            Row(Modifier.weight(1f).alignByBaseline()) {
                NameText(chat.title, Modifier.weight(1f, fill = false).alignByBaseline(), MaterialTheme.typography.titleLarge)
                if (!large) Time(stamp(newest.time), Modifier.padding(start = 12.dp).alignByBaseline())
            }
            Text(
                "$count",
                Modifier.padding(start = 16.dp).alignByBaseline().clearAndSetSemantics { contentDescription = messages(count) },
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
    Row(modifier.fillMaxWidth().background(board.low).padding(start = Side, end = Side, top = 12.dp)) {
        Column(Modifier.weight(1f).alignByBaseline()) {
            Text(line(m, m.senderName.takeIf { m.groupName != null }), style = MaterialTheme.typography.bodyLarge, color = board.ink)
            if (large) Time(stamp(m.time), Modifier.padding(top = 4.dp))
        }
        if (!large) Time(stamp(m.time), Modifier.padding(start = 12.dp).alignByBaseline())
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
