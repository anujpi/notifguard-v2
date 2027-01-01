package com.anuj.notifguard.ui.screens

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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.anuj.notifguard.ui.coverStatusBar
import com.anuj.notifguard.ui.components.Chip
import com.anuj.notifguard.ui.components.Empty
import com.anuj.notifguard.ui.components.Face
import com.anuj.notifguard.ui.components.Hairline
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.LaneRow
import com.anuj.notifguard.ui.components.Lanes
import com.anuj.notifguard.ui.components.LinkRow
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.components.NameText
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.Time
import com.anuj.notifguard.ui.components.lanePage
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.components.rememberLanes
import com.anuj.notifguard.ui.theme.cord
import com.anuj.notifguard.ui.dayLabel
import com.anuj.notifguard.ui.dayOf
import com.anuj.notifguard.ui.discreet
import com.anuj.notifguard.ui.mark
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.WhiteCord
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
    val all = discreet(stored.orEmpty(), contacts)
    val visible = all.filter { filter == null || it.contactId == filter }
    val days = visible.groupBy { dayOf(it.time) }
    // With nobody picked there is nothing to hang a cord on, and the text takes the ordinary edge.
    val bare = people.isEmpty()
    // Reading doesn't change a time, so the order only moves when a message arrives.
    val newest = people.sortedByDescending { c -> all.firstOrNull { it.contactId == c.id }?.time ?: 0L }
    val chosen = people.firstOrNull { it.id == filter }
    // Not before the messages are in, or the lanes would be seen swapping places.
    val everyone = rememberLanes(if (stored == null) emptyList() else newest)
    // A lone lane stands where the nearest one did, so filtering moves neither the text nor the filters.
    val lanes = if (chosen == null || people.size == 1) everyone else remember(chosen.id, chosen.aura) { Lanes(listOf(chosen.aura.cord), listOf(chosen.id, -1L)) }
    val edge = when (people.size) {
        0 -> Side
        1 -> Lanes.Single
        else -> Lanes.Gutter
    }
    val list = rememberLazyListState()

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
                    // Low enough that the bend of the cords passes above it.
                    Text(
                        "Inbox",
                        Modifier.padding(start = edge, end = Side, top = if (bare) 28.dp else 60.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.displayMedium,
                        color = LocalBoard.current.ink,
                    )
                    val count = discreet(quiet, contacts).size
                    LinkRow(
                        "Quiet box",
                        null,
                        Modifier.padding(start = edge - Side),
                        value = if (count == 1) "1 message" else if (count > 1) "$count messages" else null,
                    ) { go(Routes.QUIET) }
                    Hairline(Modifier.padding(start = edge, end = Side))
                    if (!bare && all.isNotEmpty()) LazyRow(
                        // Clipped at the text edge, so filters never slide across the cords.
                        Modifier.padding(start = edge, top = 12.dp, bottom = 8.dp),
                        contentPadding = PaddingValues(end = Side),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item { Chip("All", filter == null) { filter = null } }
                        items(newest, key = { it.id }) { c -> Chip(c.name.short(), filter == c.id) { filter = if (filter == c.id) null else c.id } }
                    }
                }
            }
            if (stored != null && visible.isEmpty()) item {
                Box(Modifier.padding(start = edge - Side)) {
                    if (filter == null) Empty("Nothing to read", if (bare) "Messages from chats that can reach you collect here." else "Their messages collect here.")
                    else Empty("Nothing from them yet", "Their next message will show up here.")
                }
            }
            days.forEach { (day, messages) ->
                item(key = "day-$day") {
                    Heading(dayLabel(day), Modifier.padding(start = edge, end = Side, top = 20.dp, bottom = 8.dp))
                }
                items(messages, key = { it.id }) { m ->
                    val contact = contacts.firstOrNull { it.id == m.contactId }
                    InboxRow(lanes, edge, m, contact, unread = !m.read || m.id in fresh) {
                        graph.chats.open(m.notificationKey, m.packageName)
                        scope.launch { graph.repository.markRead(MessageBox.INBOX, m.contactId) }
                    }
                }
            }
        }
    }
}

/** A filter is a way in, not the place to read a whole name. */
private fun String.short() = if (length <= 18) this else take(16).trimEnd() + "…"

@Composable
private fun InboxRow(lanes: Lanes, edge: Dp, m: StoredMessage, contact: Contact?, unread: Boolean, onOpen: () -> Unit) {
    val board = LocalBoard.current
    val type = MaterialTheme.typography
    val top = 10.dp
    val stopAt = top + with(LocalDensity.current) { type.titleLarge.lineHeight.toDp() } / 2
    val title = if (contact?.kind == ContactKind.GROUP) contact.name else m.groupName ?: contact?.name ?: m.senderName
    // The plug already carries their symbol.
    val name = contact?.symbol?.let { title.replace(it, "").trim() }?.ifEmpty { title } ?: title
    LaneRow(
        lanes,
        stop = if (lanes.cords.isEmpty()) null else lanes.of(m.contactId),
        stopAt = stopAt,
        gutter = edge,
        face = {
            if (contact != null) Face(contact, 32.dp)
            else Face(WhiteCord, mark(m.senderName), 32.dp)
        },
    ) {
        Column(Modifier.fillMaxWidth().pressable(label = "Open chat", onClick = onOpen).padding(end = Side, top = top, bottom = top)) {
            // At large text the time would squeeze the name, so it moves under it.
            if (LocalDensity.current.fontScale > 1.15f) {
                NameText(name, Modifier.fillMaxWidth(), style = type.titleLarge)
                Time(clock(m.time), Modifier.padding(top = 2.dp), strong = unread)
            } else Row {
                NameText(name, Modifier.weight(1f).padding(end = 12.dp).alignByBaseline(), style = type.titleLarge)
                Time(clock(m.time), Modifier.alignByBaseline(), strong = unread)
            }
            Text(
                if (m.groupName != null) "${m.senderName}: ${m.text}" else m.text,
                Modifier.padding(top = 2.dp),
                style = if (unread) type.bodyLarge.copy(fontWeight = FontWeight.SemiBold) else type.bodyLarge,
                color = if (unread) board.ink else board.sub,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            Time(appLabel(m.packageName), Modifier.padding(top = 6.dp))
        }
    }
}
