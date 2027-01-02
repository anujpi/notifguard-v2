package com.anuj.notifguard.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.service.whenDue
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.Sheet
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.line
import com.anuj.notifguard.ui.theme.LocalBoard
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Asks when to be reminded of a message. The frame around the pages holds the sheet. */
val LocalRemind = staticCompositionLocalOf<(StoredMessage) -> Unit> { {} }

/** Held down, the message can be reminded of. A screen reader has it as an action. */
fun Modifier.remindable(message: StoredMessage): Modifier = composed {
    val ask = LocalRemind.current
    val haptic = LocalHapticFeedback.current
    semantics { customActions = listOf(CustomAccessibilityAction("Remind me") { ask(message); true }) }
        .pointerInput(message.id) {
            awaitEachGesture {
                // Seen before the row's own tap, so that a long hold can take the press from it.
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        // Lifted, or a scroll has taken it.
                        if (event.changes.none { it.pressed } || event.changes.any { it.isConsumed && !it.changedToDownIgnoreConsumed() }) break
                    }
                    true
                }
                if (ended != null) return@awaitEachGesture
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                ask(message)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
}

/** The times offered at [now]. Tonight only while there is one left. */
internal fun remindTimes(now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Pair<String, Long>> {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    fun at(day: LocalDate, hour: Int) = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    return listOfNotNull(
        "In 1 hour" to now + 3_600_000,
        ("Tonight" to at(today, 20)).takeIf { it.second - now >= 15 * 60_000 },
        "Tomorrow morning" to at(today.plusDays(1), 8),
    )
}

/** Android's own date and time dialogs, one after the other. */
private fun pickTime(context: Context, onPick: (Long) -> Unit) {
    val now = ZonedDateTime.now()
    DatePickerDialog(context, { _, year, month, day ->
        TimePickerDialog(context, { _, hour, minute ->
            val at = LocalDate.of(year, month + 1, day).atTime(LocalTime.of(hour, minute)).atZone(now.zone).toInstant().toEpochMilli()
            if (at > System.currentTimeMillis()) onPick(at)
            else Toast.makeText(context, "That time has passed", Toast.LENGTH_SHORT).show()
        }, 9, 0, false).show()
    }, now.year, now.monthValue - 1, now.dayOfMonth).apply { datePicker.minDate = now.toInstant().toEpochMilli() - 1000 }.show()
}

@Composable
fun RemindSheet(visible: Boolean, words: String, onClose: () -> Unit, onPick: (Long) -> Unit) {
    val context = LocalContext.current
    Sheet(visible, "Remind me", onClose) {
        Text(
            words,
            Modifier.padding(start = Side, end = Side, bottom = 12.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = LocalBoard.current.sub,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Column(Modifier.fillMaxWidth().padding(horizontal = Side), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val times = remember(visible) { remindTimes(System.currentTimeMillis()) }
            times.forEach { (label, at) -> PlateButton(label, Modifier.fillMaxWidth(), ButtonTone.FLAT) { onPick(at) } }
            PlateButton("Pick a time", Modifier.fillMaxWidth(), ButtonTone.FLAT) { pickTime(context, onPick) }
        }
    }
}

/** What a toast says once it is set. */
internal fun remindSet(at: Long) = "Reminder set: ${whenDue(at, false, System.currentTimeMillis())}"

@Composable
fun RemindHost(graph: AppGraph, message: StoredMessage?, onClose: () -> Unit) {
    // Held so the sheet still says it while it leaves.
    var shown by remember { mutableStateOf(message) }
    if (message != null) shown = message
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val current = shown ?: return
    RemindSheet(message != null, current.line, onClose) { at ->
        onClose()
        scope.launch(NonCancellable) {
            if (graph.repository.dues.remind(current.id, at)) withContext(Dispatchers.Main) { Toast.makeText(context, remindSet(at), Toast.LENGTH_SHORT).show() }
        }
    }
}
