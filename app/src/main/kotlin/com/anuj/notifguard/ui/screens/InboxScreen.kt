package com.anuj.notifguard.ui.screens

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.IconTap
import androidx.compose.foundation.layout.offset
import com.anuj.notifguard.ui.line
import com.anuj.notifguard.data.chat
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.answerTo
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.LocalAnswer
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import com.anuj.notifguard.ui.components.BarFade
import com.anuj.notifguard.ui.components.TextReach
import com.anuj.notifguard.ui.components.fitsBeside
import com.anuj.notifguard.ui.theme.AnekTight
import com.anuj.notifguard.ui.theme.PlateShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box as MessageBox
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.TabBarSpace
import com.anuj.notifguard.ui.appLabel
import com.anuj.notifguard.ui.clock
import com.anuj.notifguard.ui.components.Chip
import com.anuj.notifguard.ui.components.Empty
import com.anuj.notifguard.ui.components.Face
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.LaneRow
import com.anuj.notifguard.ui.components.Lanes
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.components.NameText
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.Time
import com.anuj.notifguard.ui.components.lanePage
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.components.rememberLanes
import com.anuj.notifguard.ui.coverStatusBar
import com.anuj.notifguard.ui.dayLabel
import com.anuj.notifguard.ui.dayOf
import com.anuj.notifguard.ui.discreet
import com.anuj.notifguard.ui.mark
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.WhiteCord
import com.anuj.notifguard.ui.theme.cord
import kotlinx.coroutines.launch

@Composable
fun InboxScreen(graph: AppGraph, go: (String) -> Unit) {
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val stored by remember(graph) { graph.repository.messages(MessageBox.INBOX) }.collectAsStateWithLifecycle(null)
    val quiet by remember(graph) { graph.repository.messages(MessageBox.QUIET) }.collectAsStateWithLifecycle(emptyList())
    var filter by rememberSaveable { mutableStateOf<Long?>(null) }
    var fresh by remember { mutableStateOf(emptySet<Long>()) }
    val scope = rememberCoroutineScope()
    // Opening the inbox reads it, but what was new keeps its weight until you leave.
    LaunchedEffect(stored) {
        val new = stored?.filter { !it.read }.orEmpty()
        if (new.isNotEmpty()) {
            fresh = fresh + new.map { it.id }
            graph.repository.markRead(MessageBox.INBOX)
        }
    }
    val people = contacts.filter { it.tier == Tier.PICKED }.sortedBy { it.id }
    val all = remember(stored, contacts) { discreet(stored.orEmpty(), contacts) }
    val usual = remember(all) { usualApps(all) }
    // One person needs no filter.
    val chosen = people.takeIf { it.size > 1 }?.firstOrNull { it.id == filter }
    val visible = all.filter { chosen == null || it.contactId == chosen.id }
    val days = visible.groupBy { dayOf(it.time) }
    // Reading doesn't change a time, so the order only moves when a message arrives.
    val newest = people.sortedByDescending { c -> all.firstOrNull { it.contactId == c.id }?.time ?: 0L }
    // Not before the messages are in, or the lanes would be seen swapping places.
    val shown = if (stored == null) emptyList() else chosen?.let(::listOf) ?: newest
    val own = rememberLanes(shown)
    // Text keeps one edge however many lanes there are, so the title never moves.
    val lanes = remember(own) { Lanes(own.cords, shown.map { it.id }, Lanes.Gutter) }
    val edge = lanes.gutter
    val answerable by graph.chats.answerable.collectAsStateWithLifecycle()
    val answer = LocalAnswer.current
    val held = remember(quiet, contacts) { discreet(quiet, contacts).size }
    // Only the last word of each chat, and only if it isn't his.
    val last = remember(all) { all.distinctBy { Triple(it.contactId, it.packageName, it.groupName) }.map { it.id }.toSet() }
    val list = rememberLazyListState()
    val filters = rememberLazyListState()

    Box(
        Modifier.fillMaxSize()
            // Once scrolled, the cords stop short of the clock.
            .coverStatusBar { if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else 100_000f }
            .lanePage(lanes, LocalCamera.current) {
            if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else 100_000f
        },
    ) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            state = list,
            contentPadding = PaddingValues(bottom = TabBarSpace),
        ) {
            item(key = "top") {
                Column(Modifier.fillMaxWidth()) {
                    TitleRow(
                        Modifier.padding(start = edge, end = Side - TextReach, top = TitleTop),
                        title = {
                            Text(
                                "Inbox",
                                Modifier.semantics { heading() },
                                style = MaterialTheme.typography.headlineLarge,
                                color = LocalBoard.current.ink,
                                maxLines = 1,
                            )
                        },
                        search = { if (all.isNotEmpty() || held > 0) IconTap(Glyph.SEARCH, "Search messages") { go(Routes.SEARCH) } },
                        link = { QuietLink(held) { go(Routes.QUIET) } },
                    )
                    if (people.size > 1 && all.isNotEmpty()) LazyRow(
                        // Clipped at the text edge, so filters never slide across the cords.
                        Modifier.padding(start = edge, top = 4.dp).fadeSides({ filters.canScrollBackward }, { filters.canScrollForward }),
                        state = filters,
                        contentPadding = PaddingValues(end = Side),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item { Chip("All", chosen == null) { filter = null } }
                        items(newest, key = { it.id }) { c -> Chip(c.name.short(), chosen?.id == c.id) { filter = if (chosen?.id == c.id) null else c.id } }
                    }
                }
            }
            if (stored != null && visible.isEmpty()) item {
                Box(Modifier.padding(start = edge - Side)) {
                    if (chosen == null) Empty("Nothing to read", if (people.isEmpty()) "Messages from chats that can reach you collect here." else "Their messages collect here.")
                    else Empty("Nothing from them yet", "Their next message will show up here.")
                }
            }
            days.forEach { (day, messages) ->
                item(key = "day-$day") {
                    Heading(dayLabel(day), Modifier.padding(start = edge, end = Side, top = 12.dp))
                }
                items(messages, key = { it.id }) { m ->
                    val contact = contacts.firstOrNull { it.id == m.contactId }
                    InboxRow(lanes, m, contact, unread = !m.read || m.id in fresh, app = m.packageName.takeIf { it != usual[m.contactId] },
                        onAnswer = if (!m.mine && m.id in last && m.chat in answerable) { { answer(m) } } else null) {
                        graph.chats.open(m.notificationKey, m.packageName)
                        scope.launch { graph.repository.markRead(MessageBox.INBOX, m.contactId) }
                    }
                }
            }
        }
    }
}

/** Puts the top of the title 56 dp down a phone with a 34 dp status bar. */
private val TitleTop = 19.dp

/**
 * The title, search and the way to the Quiet box on one line, the two at the right. Where the three don't fit, the link
 * goes under the title and search stays up with it.
 */
@Composable
private fun TitleRow(modifier: Modifier, title: @Composable () -> Unit, search: @Composable () -> Unit, link: @Composable () -> Unit) {
    Layout(listOf(title, search, link), modifier.fillMaxWidth()) { (titles, glyphs, links), constraints ->
        val free = constraints.copy(minWidth = 0, minHeight = 0)
        val name = titles.first().measure(free)
        val glyph = glyphs.firstOrNull()?.measure(free)
        val way = links.first().measure(free)
        val width = constraints.maxWidth
        val beside = name.width + (glyph?.width ?: 0) + way.width <= width
        // Words share a baseline; the glyph is centred on the title's line, and doesn't move it.
        val base = if (beside) maxOf(name[FirstBaseline], way[FirstBaseline]) else name[FirstBaseline]
        val top = base - name[FirstBaseline]
        val glyphTop = top + (name.height - (glyph?.height ?: 0)) / 2
        val wayTop = if (beside) base - way[FirstBaseline] else maxOf(top + name.height, glyphTop + (glyph?.height ?: 0))
        layout(width, maxOf(top + name.height, wayTop + way.height)) {
            name.placeRelative(0, top)
            glyph?.placeRelative(width - (if (beside) way.width else 0) - glyph.width, glyphTop)
            // Under the title its words, not its touch area, start on the text edge.
            way.placeRelative(if (beside) width - way.width else -TextReach.roundToPx(), wayTop)
        }
    }
}

/** The app each person usually writes from: the one most of their messages came through, the newest of them on a tie. */
internal fun usualApps(messages: List<StoredMessage>): Map<Long?, String> =
    messages.sortedByDescending { it.time }.groupBy { it.contactId }.mapValues { (_, theirs) ->
        theirs.groupingBy { it.packageName }.eachCount().maxBy { it.value }.key
    }

/** Whole words only, and never less than the first one. */
private fun String.short(): String {
    if (length <= 18) return this
    val words = split(' ')
    var n = 1
    while (n < words.size && words.take(n + 1).joinToString(" ").length <= 16) n++
    val kept = words.take(n).joinToString(" ")
    return if (n == words.size) kept else kept.trimEnd { !it.isLetterOrDigit() } + "…"
}

/** The way to everyone else's messages, as words beside the title. Looks and presses like a text button. */
@Composable
private fun QuietLink(count: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val board = LocalBoard.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(
        modifier
            .clickable(source, null, role = Role.Button, onClick = onClick)
            .background(if (pressed) board.low else Color.Transparent, PlateShape)
            .heightIn(min = 48.dp)
            .padding(horizontal = TextReach),
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.drawBehind { drawRect(board.line, Offset(0f, size.height), Size(size.width, 2.dp.toPx())) }) {
            val style = MaterialTheme.typography.titleMedium
            Text("Quiet box", style = style, color = board.ink, maxLines = 1)
            if (count > 0) Text("$count", Modifier.padding(start = 4.dp), style = style, color = board.ink, maxLines = 1)
        }
    }
}

/** Fades a row out at whichever end has more to scroll to. */
private fun Modifier.fadeSides(start: () -> Boolean, end: () -> Boolean): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val fade = BarFade.toPx()
        val from = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, fade)
        val to = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - fade, size.width)
        onDrawWithContent {
            drawContent()
            if (start()) drawRect(from, size = Size(fade, size.height), blendMode = BlendMode.DstIn)
            if (end()) drawRect(to, Offset(size.width - fade, 0f), Size(fade, size.height), blendMode = BlendMode.DstIn)
        }
    }

@Composable
private fun InboxRow(lanes: Lanes, m: StoredMessage, contact: Contact?, unread: Boolean, app: String?, onAnswer: (() -> Unit)?, onOpen: () -> Unit) {
    val board = LocalBoard.current
    val type = MaterialTheme.typography
    val density = LocalDensity.current
    // 28 between one row's last line and the next name: 8 above and 20 below.
    val top = 8.dp
    val stopAt = top + with(density) { type.titleLarge.lineHeight.toDp() } / 2
    val title = if (contact?.kind == ContactKind.GROUP) contact.name else m.groupName ?: contact?.name ?: m.senderName
    // The plug already carries their symbol.
    val name = contact?.symbol?.let { title.replace(it, "").trim() }?.ifEmpty { title } ?: title
    LaneRow(
        lanes,
        stop = if (lanes.cords.isEmpty()) null else lanes.of(m.contactId),
        stopAt = stopAt,
        face = {
            if (contact != null) Face(contact, 32.dp)
            else Face(WhiteCord, mark(m.senderName), 32.dp)
        },
    ) {
        Column {
            BoxWithConstraints(
                Modifier.fillMaxWidth().pressable(label = "Open chat", onClick = onOpen)
                    .semantics(mergeDescendants = true) { if (unread) stateDescription = "Unread" }
                    .padding(end = Side, top = top, bottom = if (onAnswer == null) 20.dp else 0.dp),
            ) {
                val large = density.fontScale > 1.15f
                val time = clock(m.time)
                val under = large || !fitsBeside(name, time, type.titleLarge, constraints.maxWidth)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (under) {
                        NameText(name, Modifier.fillMaxWidth(), style = type.titleLarge)
                    } else Row {
                        NameText(name, Modifier.weight(1f).padding(end = 12.dp).alignByBaseline(), style = type.titleLarge)
                        Time(time, Modifier.alignByBaseline(), strong = unread)
                    }
                    Text(
                        m.line,
                        style = if (unread) type.bodyLarge.copy(fontWeight = FontWeight.SemiBold) else type.bodyLarge,
                        color = if (unread) board.ink else board.sub,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (under) Time(time, strong = unread)
                    if (app != null) Time(appLabel(app))
                }
            }
            if (onAnswer != null) PlateButton(
                "Reply",
                Modifier.offset(x = -TextReach).padding(bottom = 6.dp).semantics { contentDescription = answerTo(m, title) },
                ButtonTone.TEXT,
                onClick = onAnswer,
            )
        }
    }
}
