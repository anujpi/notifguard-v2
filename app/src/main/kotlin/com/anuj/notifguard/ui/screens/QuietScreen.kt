package com.anuj.notifguard.ui.screens

import com.anuj.notifguard.ui.appLabel
import androidx.compose.animation.animateContentSize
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
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.ui.components.Appear
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Confirm
import com.anuj.notifguard.ui.components.Empty
import com.anuj.notifguard.ui.components.Hairline
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PillButton
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.discreet
import com.anuj.notifguard.ui.stamp
import com.anuj.notifguard.ui.theme.GuardColors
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
                if (chats.isNotEmpty()) PillButton("Clear all", tone = ButtonTone.LINE) { confirm = true }
            }
            ScreenTitle("Quiet box")
            Note("Arrived without a sound. Tap a chat to read more.", Modifier.padding(horizontal = Side, vertical = 8.dp))
            if (stored != null && chats.isEmpty()) Empty("All clear", "Messages from everyone you didn't pick wait here until you want them.", aura = Aura.ICE)
            LazyColumn(Modifier.weight(1f).navigationBarsPadding(), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(chats.size, key = { chats[it].first.toString() }) { i ->
                    val (key, messages) = chats[i]
                    val (app, title) = key
                    val open = expanded == key.toString()
                    Appear(i) {
                        Column(Modifier.animateContentSize()) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .pressable(label = if (open) "Show less" else "Show more") { expanded = if (open) "" else key.toString() }
                                    .padding(horizontal = Side, vertical = 14.dp),
                            ) {
                                Row {
                                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = GuardColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(stamp(messages.first().time), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodySmall, color = GuardColors.Muted)
                                }
                                Text(
                                    appLabel(app) + if (messages.size > 1) " · ${messages.size} messages" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GuardColors.Muted,
                                )
                                (if (open) messages else messages.take(1)).asReversed().forEach { m ->
                                    Note(
                                        if (m.groupName != null) "${m.senderName}: ${m.text}" else m.text,
                                        Modifier.padding(top = 6.dp),
                                        color = GuardColors.Text.copy(alpha = 0.85f),
                                    )
                                }
                                if (open) LayoutBox(Modifier.padding(top = 12.dp)) {
                                    PillButton("Open chat", tone = ButtonTone.LINE) { graph.chats.open(messages.first().notificationKey, app) }
                                }
                            }
                            Hairline(Modifier.padding(horizontal = Side))
                        }
                    }
                }
            }
        }
        Confirm(confirm, "Clear the quiet box?", "The messages stay in their own apps. Only this list is emptied.", "Clear", {
            confirm = false
            scope.launch { graph.repository.clear(Box.QUIET) }
        }) { confirm = false }
    }
}
