package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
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
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Habit
import com.anuj.notifguard.core.TextCleaner
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.privateIn
import com.anuj.notifguard.data.ChatHabit
import com.anuj.notifguard.data.SeenSender
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TextReach
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch

/** The chats worth suggesting at [now], the most opened first. Looked at again here, against who is private this moment. */
internal fun suggestions(habits: List<ChatHabit>, contacts: List<Contact>, now: Long): List<SeenSender> {
    val today = Habit.day(now)
    return habits.filter { habit ->
        val chat = habit.chat
        Habit.due(habit.days, habit.hiddenUntil, habit.notNows, now) &&
            !privateIn(chat.packageName, chat.displayName, chat.isGroup, chat.handles, contacts) &&
            contacts.none { it.recognises(chat) }
    }
        .sortedWith(compareByDescending<ChatHabit> { Habit.times(it.days, today) }.thenByDescending { it.chat.lastSeen })
        .map { it.chat }
}

internal fun SeenSender.sameChat(other: SeenSender) =
    packageName == other.packageName && isGroup == other.isGroup && TextCleaner.key(displayName) == TextCleaner.key(other.displayName)

/**
 * The first rows of the Add sheet. Chosen as it opens and then left alone, so that a row plugged in stays under his
 * finger. Each is the sheet's own row for that chat where there is one, out of [seen].
 */
@Composable
internal fun rememberOften(graph: AppGraph, visible: Boolean, contacts: List<Contact>, seen: List<SeenSender>): List<SeenSender> {
    val habits by remember(graph) { graph.repository.habits.all() }.collectAsStateWithLifecycle(null)
    val chosen = remember(visible, habits == null) { suggestions(habits.orEmpty(), contacts, System.currentTimeMillis()).take(OFTEN) }
    return chosen
        .filter { chat -> !privateIn(chat.packageName, chat.displayName, chat.isGroup, chat.handles, contacts) }
        .map { chat -> seen.firstOrNull { it.sameChat(chat) } ?: chat }
}

private const val OFTEN = 3

/** One quiet line under the people on Home: a chat he keeps opening, to be plugged in or not. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Suggestion(graph: AppGraph, contacts: List<Contact>, modifier: Modifier) {
    val habits by remember(graph) { graph.repository.habits.all() }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    // Who was just plugged in from here, until he leaves.
    var added by rememberSaveable { mutableStateOf<Long?>(null) }
    var saving by remember { mutableStateOf(false) }
    val within = modifier.fillMaxWidth().padding(start = Side - TextReach, bottom = 12.dp)
    val done = contacts.firstOrNull { it.id == added && it.tier == Tier.PICKED }
    if (done != null) {
        LinkedNote("${done.name} can reach you now", { added = null; scope.launch(NonCancellable) { graph.repository.deleteContact(done.id) } }, within)
        return
    }
    val chat = remember(habits, contacts) { suggestions(habits, contacts, System.currentTimeMillis()).firstOrNull() } ?: return
    Column(within) {
        Question(if (chat.isGroup) "You often open messages in ${chat.displayName}" else "You often open ${chat.displayName}'s messages")
        FlowRow {
            PlateButton("Plug in", tone = ButtonTone.TEXT) {
                if (saving) return@PlateButton
                saving = true
                scope.launch(NonCancellable) {
                    val id = graph.repository.saveContact(pickedFrom(chat, graph.repository.contacts.value))
                    if (id != 0L) added = id
                    saving = false
                }
            }
            PlateButton("Not now", tone = ButtonTone.TEXT) { scope.launch(NonCancellable) { graph.repository.habits.notNow(chat.id) } }
        }
    }
}
