package com.anuj.notifguard.ui.screens

import com.anuj.notifguard.ui.clock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.TabBarSpace
import com.anuj.notifguard.ui.components.Appear
import com.anuj.notifguard.ui.components.Chip
import com.anuj.notifguard.ui.components.Empty
import com.anuj.notifguard.ui.components.Hairline
import com.anuj.notifguard.ui.components.LinkRow
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.dayLabel
import com.anuj.notifguard.ui.dayOf
import com.anuj.notifguard.ui.discreet
import com.anuj.notifguard.ui.theme.GuardColors
import kotlinx.coroutines.launch

@Composable
fun InboxScreen(graph: AppGraph, go: (String) -> Unit) {
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val stored by remember(graph) { graph.repository.messages(Box.INBOX) }.collectAsStateWithLifecycle(null)
    val quiet by remember(graph) { graph.repository.messages(Box.QUIET) }.collectAsStateWithLifecycle(emptyList())
    var filter by rememberSaveable { mutableStateOf<Long?>(null) }
    var fresh by remember { mutableStateOf(emptySet<Long>()) }
    val scope = rememberCoroutineScope()
    // Opening the inbox reads it, but what was new keeps its dot until you leave.
    LaunchedEffect(stored) {
        val new = stored?.filter { !it.read }.orEmpty()
        if (new.isNotEmpty()) {
            fresh = fresh + new.map { it.id }
            graph.repository.markRead(Box.INBOX)
        }
    }
    val people = contacts.filter { it.tier == Tier.PICKED }
    val visible = discreet(stored.orEmpty(), contacts).filter { filter == null || it.contactId == filter }
    val days = visible.groupBy { dayOf(it.time) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(top = 28.dp, bottom = TabBarSpace + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
    ) {
        item { ScreenTitle("Inbox") }
        item {
            val count = discreet(quiet, contacts).size
            LinkRow("Quiet box", "Everyone else, without a sound", value = if (count > 0) "$count" else null) { go(Routes.QUIET) }
            Hairline(Modifier.padding(horizontal = Side))
        }
        if (people.isNotEmpty()) item {
            LazyRow(
                Modifier.padding(vertical = 8.dp),
                contentPadding = PaddingValues(horizontal = Side),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { Chip("All", filter == null) { filter = null } }
                items(people, key = { it.id }) { c -> Chip(c.name, filter == c.id, dot = c.aura) { filter = if (filter == c.id) null else c.id } }
            }
        }
        if (stored != null && visible.isEmpty()) item {
            if (filter == null) Empty("Nothing to read", "Messages from the people you picked will collect here, newest first.")
            else Empty("Nothing from them yet", "Their next message will show up here.")
        }
        var index = 0
        days.forEach { (day, messages) ->
            item(key = "day-$day") { Note(dayLabel(day), Modifier.padding(start = Side, top = 14.dp, bottom = 4.dp), color = GuardColors.Text) }
            val first = index
            items(messages.size, key = { messages[it].id }) { i ->
                val m = messages[i]
                Appear(first + i) {
                    MessageRow(m, contacts.firstOrNull { it.id == m.contactId }, unread = !m.read || m.id in fresh, time = clock(m.time)) {
                        graph.chats.open(m.notificationKey, m.packageName)
                        scope.launch { graph.repository.markRead(Box.INBOX, m.contactId) }
                    }
                }
            }
            index += messages.size
        }
    }
}
