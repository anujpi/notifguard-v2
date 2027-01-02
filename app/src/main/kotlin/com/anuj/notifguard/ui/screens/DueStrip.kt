package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.data.DueItem
import com.anuj.notifguard.data.NOTE
import com.anuj.notifguard.service.shownDues
import com.anuj.notifguard.service.whenDue
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Detail
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.IconTap
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.TextReach
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch

private const val SHOWN = 3

/** The next dates at the top of the Inbox. Nothing at all while there are none. */
@Composable
fun DueStrip(graph: AppGraph, modifier: Modifier = Modifier) {
    val all by remember(graph) { graph.repository.dues.all() }.collectAsStateWithLifecycle(emptyList())
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val now = System.currentTimeMillis()
    val items = shownDues(all, contacts, settings, now).sortedBy { it.remind ?: it.due }
    if (items.isEmpty()) return
    Column(modifier.fillMaxWidth()) {
        Heading("Due", Modifier.padding(top = 12.dp))
        items.take(if (open) items.size else SHOWN).forEach { item ->
            key(item.id) {
                DueRow(
                    item, now,
                    onOpen = { if (item.box != NOTE) graph.chats.open(item.notificationKey, item.packageName) },
                    onDrop = { scope.launch(NonCancellable) { graph.repository.dues.drop(item.id) } },
                )
            }
        }
        if (items.size > SHOWN) PlateButton(
            if (open) "Show fewer" else "${items.size - SHOWN} more",
            Modifier.offset(x = -TextReach),
            ButtonTone.TEXT,
        ) { open = !open }
    }
}

/** When, who and the words, with a way to be rid of it: the cross, or a swipe to the side. */
@Composable
private fun DueRow(item: DueItem, now: Long, onOpen: () -> Unit, onDrop: () -> Unit) {
    var moved by remember { mutableStateOf(0f) }
    val far = with(LocalDensity.current) { 96.dp.toPx() }
    val who = item.groupName ?: item.senderName
    val due = item.due
    val time = buildString {
        if (due != null) append(whenDue(due, item.allDay, now))
        item.remind?.let {
            if (isNotEmpty()) append(", ")
            append("Reminder ${whenDue(it, false, now)}")
        }
        if (item.changed) append(". Changed")
    }
    val words = listOf(who, item.text).filter { it.isNotEmpty() }.joinToString(": ")
    Row(
        Modifier.fillMaxWidth()
            .offset { IntOffset(moved.roundToInt(), 0) }
            .draggable(
                rememberDraggableState { moved += it },
                Orientation.Horizontal,
                onDragStopped = { if (abs(moved) > far) onDrop() else moved = 0f },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(1f).pressable(label = "Open chat", onClick = onOpen).semantics(mergeDescendants = true) {}.padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(time, style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink)
            if (words.isNotEmpty()) Text(words, style = MaterialTheme.typography.bodyLarge, color = LocalBoard.current.sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.box == NOTE) Detail("Shared with NotifGuard")
        }
        IconTap(Glyph.CLOSE, "Drop ${words.ifEmpty { "reminder" }}", onClick = onDrop)
    }
}
