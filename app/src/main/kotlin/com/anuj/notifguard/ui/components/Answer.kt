package com.anuj.notifguard.ui.components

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
    Sheet(to != null, answerTo(message, name), onClose) {
        Text(
            message.line,
            Modifier.padding(start = Side, end = Side, bottom = 12.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = LocalBoard.current.sub,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        AnswerLine(graph, message, "Your reply", Modifier.padding(horizontal = Side), focused = true, onSent = onClose)
    }
}

/** A field and what sends it. What is typed stays when it could not be sent. */
@Composable
fun AnswerLine(graph: AppGraph, to: StoredMessage, hint: String, modifier: Modifier = Modifier, focused: Boolean = false, onText: (String) -> Unit = {}, onSent: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var text by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    val send: () -> Unit = {
        if (text.isNotBlank() && !sending) {
            sending = true
            scope.launch {
                failed = !graph.answer(to, text.trim())
                sending = false
                if (!failed) {
                    text = ""
                    onText("")
                    onSent()
                }
            }
        }
    }
    if (focused) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(modifier.fillMaxWidth()) {
        if (failed) Note("It wasn't sent. Open the chat to reply there.", Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
        Row(verticalAlignment = Alignment.Bottom) {
            Field(text, { text = it; onText(it) }, hint, Modifier.weight(1f).focusRequester(focus), lines = 4, onSend = send)
            PlateButton("Send", Modifier.padding(start = 12.dp), enabled = text.isNotBlank(), onClick = send)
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
