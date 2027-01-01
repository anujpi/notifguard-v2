package com.anuj.notifguard.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box as LayoutBox
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.appLabel
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Confirm
import com.anuj.notifguard.ui.components.Empty
import com.anuj.notifguard.ui.components.Lanes
import com.anuj.notifguard.ui.components.NameText
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.SocketMark
import com.anuj.notifguard.ui.components.Time
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.discreet
import com.anuj.notifguard.ui.stamp
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.moving
import kotlinx.coroutines.launch

@Composable
fun QuietScreen(graph: AppGraph, back: () -> Unit) {
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val stored by remember(graph) { graph.repository.messages(Box.QUIET) }.collectAsStateWithLifecycle(null)
    var confirm by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val chats = discreet(stored.orEmpty(), contacts).groupBy { it.packageName to (it.groupName ?: it.senderName) }.toList()
    LaunchedEffect(stored?.size) {
        if (stored?.any { !it.read } == true) graph.repository.markRead(Box.QUIET)
    }

    LayoutBox(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(back) {
                if (chats.isNotEmpty()) PlateButton("Clear all", tone = ButtonTone.LINE) { confirm = true }
            }
            LazyColumn(Modifier.weight(1f).navigationBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
                item {
                    ScreenTitle("Quiet box")
                    if (chats.isNotEmpty()) Note("These arrived without a sound.", Modifier.padding(start = Side, end = Side, top = 8.dp, bottom = 12.dp))
                    if (stored != null && chats.isEmpty()) Empty("Nothing here", "Messages from everyone else wait here, without a sound.")
                }
                items(chats.size, key = { chats[it].first.toString() }) { i ->
                    val (key, messages) = chats[i]
                    val (app, title) = key
                    val open = expanded == key.toString()
                    QuietChat(
                        title,
                        appLabel(app),
                        messages,
                        open,
                        toggle = { expanded = if (open) "" else key.toString() },
                        openChat = { graph.chats.open(messages.first().notificationKey, app) },
                    )
                }
            }
        }
        Confirm(confirm, "Clear the Quiet box?", "The messages stay in their own apps. Only this list is emptied.", "Clear", {
            confirm = false
            scope.launch { graph.repository.clear(Box.QUIET) }
        }) { confirm = false }
    }
}

/** A chat with an empty socket beside it: nothing of theirs is plugged in. */
@Composable
private fun QuietChat(title: String, app: String, messages: List<StoredMessage>, open: Boolean, toggle: () -> Unit, openChat: () -> Unit) {
    val board = LocalBoard.current
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(label = if (open) "Show less" else "Show more", onClick = toggle)
            .animateContentSize(moving(spring(0.9f, 500f)))
            .padding(start = Side, end = Side, top = 12.dp, bottom = 12.dp),
    ) {
        SocketMark(32.dp, Modifier.padding(top = 2.dp))
        Column(Modifier.weight(1f).padding(start = Lanes.Single - Side - 32.dp)) {
            Row {
                NameText(title, Modifier.weight(1f).alignByBaseline(), MaterialTheme.typography.titleLarge, maxLines = 2)
                Time(stamp(messages.first().time), Modifier.padding(start = 12.dp).alignByBaseline())
            }
            (if (open) messages else messages.take(1)).asReversed().forEach { m ->
                Text(
                    if (m.groupName != null) "${m.senderName}: ${m.text}" else m.text,
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = board.ink,
                    maxLines = if (open) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Time(if (messages.size > 1) "$app, ${messages.size} messages" else app, Modifier.padding(top = 4.dp))
            if (open) PlateButton("Open chat", Modifier.padding(top = 12.dp), ButtonTone.LINE, onClick = openChat)
        }
    }
}
