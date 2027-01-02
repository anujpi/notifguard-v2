package com.anuj.notifguard.ui.components

import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.anuj.notifguard.ui.theme.moving
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.chat
import com.anuj.notifguard.ui.appLabel
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.key
import androidx.compose.runtime.MutableState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.answer
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.clock
import com.anuj.notifguard.ui.line
import com.anuj.notifguard.ui.morning
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlinx.coroutines.launch

/** Opens the sheet to answer a message in. Over the tab bar, so the frame around the pages holds it. */
val LocalAnswer = staticCompositionLocalOf<(StoredMessage) -> Unit> { {} }

/** What [message] is answered as. In a group everyone reads it, so it says the group. */
fun answerTo(message: StoredMessage, name: String) = "Reply to ${message.groupName ?: name}"

@Composable
fun AnswerSheet(graph: AppGraph, to: StoredMessage?, name: String, onClose: () -> Unit) {
    // Held so the sheet still says it while it leaves.
    var shown by remember { mutableStateOf(to) }
    if (to != null) shown = to
    val message = shown ?: return
    val words = message.chat?.let(viewModel<SheetDrafts>()::of)
    Sheet(to != null, answerTo(message, name), onClose) {
        Detail(appLabel(message.packageName), Modifier.padding(start = Side, end = Side, bottom = 8.dp))
        Text(
            message.line,
            // Gives way first where the screen is short, so the field stays on it.
            Modifier.weight(1f, fill = false).padding(start = Side, end = Side, bottom = 12.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = LocalBoard.current.sub,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        key(message.id) { AnswerLine(graph, message, "Your reply", Modifier.padding(horizontal = Side), focused = true, onSent = onClose, words = words) }
    }
}

/**
 * At the foot of somebody's messages: where the words go stands over the field all the while, and only he changes it.
 * [to] holds the newest message of each chat of theirs that can be answered, [here] the one he is answering. That one
 * stays when it can't be answered any more, and his words with it.
 */
@Composable
fun AnswerBar(graph: AppGraph, to: List<StoredMessage>, here: StoredMessage, name: String, modifier: Modifier = Modifier, onPick: (StoredMessage) -> Unit) {
    val all = (to + here).distinctBy { it.chat }
    val who = { m: StoredMessage -> m.groupName ?: name }
    val apps = all.associate { it.packageName to appLabel(it.packageName) }
    // Two numbers of theirs in one app: nothing tells them apart but what came last.
    val twin = { m: StoredMessage -> all.count { who(it) == who(m) && it.packageName == m.packageName } > 1 }
    Column(modifier) {
        val app = apps[here.packageName].orEmpty()
        Note(
            (if (here.groupName != null) "To ${here.groupName}, a group in $app" else "To $name in $app") + if (twin(here)) ", last heard ${clock(here.time)}" else "",
            Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = LocalBoard.current.ink,
        )
        val chats = rememberScrollState()
        if (all.size > 1) Row(
            Modifier.padding(bottom = 8.dp).fadeSides({ chats.canScrollBackward }, { chats.canScrollForward }).horizontalScroll(chats),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            all.sortedBy { it.groupName != null }.forEach { m ->
                val label = when {
                    twin(m) -> "${who(m)}, ${clock(m.time)}"
                    all.count { who(it) == who(m) } > 1 -> "${who(m)}, ${apps[m.packageName]}"
                    else -> who(m)
                }
                Chip(label, m.chat == here.chat) { onPick(m) }
            }
        }
        // Words begun for one chat don't go along to another.
        // A quick reply is his choice of chat too, as much as typing is.
        key(here.chat) { AnswerLine(graph, here, "Your reply", open = to.any { it.chat == here.chat }, onFill = { onPick(here) }) }
    }
}

/** A field and what sends it. What is typed stays when it could not be sent. */
@Composable
fun AnswerLine(
    graph: AppGraph,
    to: StoredMessage,
    hint: String,
    modifier: Modifier = Modifier,
    focused: Boolean = false,
    open: Boolean = true,
    onSent: () -> Unit = {},
    onFill: () -> Unit = {},
    /** Where the words outlast this field. */
    words: MutableState<TextFieldValue>? = null,
) {
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    // What is typed is never put in Android's saved state: it may be to somebody private.
    val own = remember { mutableStateOf(TextFieldValue()) }
    var typed by words ?: own
    val text = typed.text
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    // The sheet leaves once it has sent, and mustn't grow on the way out.
    var sent by remember { mutableStateOf(false) }
    // A phone on its side has no height for them in the vault: the row would leave none of what he is answering.
    val short = to.box == Box.VAULT && LocalConfiguration.current.screenHeightDp < 480
    var failed by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    val send: () -> Unit = {
        if (open && text.isNotBlank() && !sending) {
            sending = true
            scope.launch {
                failed = !graph.answer(to, text.trim())
                sending = false
                if (!failed) {
                    sent = true
                    typed = TextFieldValue()
                    onSent()
                }
            }
        }
    }
    // They have written again, and that can be answered.
    var shut by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) failed = false
        // A message that has just come takes a moment to be answerable again.
        else delay(500)
        shut = !open
    }
    if (focused) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(modifier.fillMaxWidth()) {
        if (failed || shut) Note(if (failed) "It wasn't sent. Open the chat to reply there." else "Open the chat to reply there.", Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
        AnimatedVisibility(
            open && !short && text.isBlank() && settings.answers.isNotEmpty() && !(focused && sent),
            enter = expandVertically(moving(tween(160))) + fadeIn(moving(tween(160))),
            exit = shrinkVertically(moving(tween(160))) + fadeOut(moving(tween(160))),
        ) {
            val quick = rememberScrollState()
            Row(
                Modifier.padding(bottom = 8.dp).fadeSides({ quick.canScrollBackward }, { quick.canScrollForward }).horizontalScroll(quick),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                settings.answers.forEach { answer ->
                    // Only fills the field: a slip must not reach anybody.
                    Chip(answer, false, Modifier.widthIn(max = 260.dp).semantics { contentDescription = "Use $answer" }, role = Role.Button) {
                        typed = TextFieldValue(answer, TextRange(answer.length))
                        onFill()
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Field(typed, { typed = it }, hint, Modifier.weight(1f).focusRequester(focus), lines = 4, onSend = send)
            PlateButton("Send", Modifier.padding(start = 12.dp), enabled = open && text.isNotBlank(), onClick = send)
        }
    }
}

/** Under something that is off: when it comes back on by itself. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Later(backAt: Long?, off: String, modifier: Modifier = Modifier, onSet: (Long?) -> Unit) {
    FlowRow(modifier.offset(x = -TextReach), itemVerticalAlignment = Alignment.CenterVertically) {
        if (backAt == null) {
            PlateButton("For 1 hour", tone = ButtonTone.TEXT) { onSet(System.currentTimeMillis() + 3_600_000) }
            PlateButton("Until 7 am", tone = ButtonTone.TEXT) { onSet(morning(System.currentTimeMillis())) }
        } else {
            Note("$off until ${clock(backAt)}", Modifier.padding(start = TextReach))
            PlateButton("Keep off", tone = ButtonTone.TEXT) { onSet(null) }
        }
    }
}
