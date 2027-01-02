package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.ModeId
import com.anuj.notifguard.core.ModeNow
import com.anuj.notifguard.core.ModeRules
import com.anuj.notifguard.core.Slot
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.endMode
import com.anuj.notifguard.core.modeAt
import com.anuj.notifguard.core.rules
import com.anuj.notifguard.core.startFor
import com.anuj.notifguard.core.startUntil
import com.anuj.notifguard.core.withRules
import com.anuj.notifguard.ui.clock
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Chip
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.RowText
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Segmented
import com.anuj.notifguard.ui.components.Sheet
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.SocketCheck
import com.anuj.notifguard.ui.components.TextReach
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.dissolve
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The mode that is on, looked at again now and then. */
@Composable
fun modeNow(settings: GuardSettings): ModeNow? {
    val now by produceState(System.currentTimeMillis(), settings) {
        while (true) {
            value = System.currentTimeMillis()
            delay(10_000)
        }
    }
    return remember(settings, now) { settings.modeAt(maxOf(now, System.currentTimeMillis())) }
}

/** One plain line while a mode is on, and the way out of it. */
@Composable
fun ModeLine(graph: AppGraph, on: ModeNow, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    Row(modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${on.mode.label} until ${clock(on.until)}",
            Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleMedium,
            color = LocalBoard.current.ink,
        )
        Spacer(Modifier.width(12.dp))
        PlateButton("End", Modifier.semantics { contentDescription = "End ${on.mode.label}" }, ButtonTone.TEXT) {
            scope.launch { graph.repository.updateSettings { it.endMode(System.currentTimeMillis()) } }
        }
    }
}

/** What a time is being asked for. */
private enum class Ask { NONE, UNTIL, FROM, TO }

private val lengths = listOf(45 to "45 min", 60 to "1 h", 120 to "2 h", 180 to "3 h")
private val weekdays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModesScreen(graph: AppGraph, back: () -> Unit) {
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    fun update(change: (GuardSettings) -> GuardSettings) {
        scope.launch { graph.repository.updateSettings(change) }
    }
    val on = modeNow(settings)?.takeIf { settings.guardOn }
    var mode by rememberSaveable { mutableStateOf(on?.mode ?: settings.lastMode) }
    val rules = settings.rules(mode)
    fun change(next: (ModeRules) -> ModeRules) = update { it.withRules(mode, next(it.rules(mode))) }

    var ask by rememberSaveable { mutableStateOf(Ask.NONE) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var days by rememberSaveable { mutableStateOf(listOf(1, 2, 3, 4, 5)) }
    var from by rememberSaveable { mutableStateOf(9 * 60) }
    var to by rememberSaveable { mutableStateOf(10 * 60) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(back)
            val scroll = rememberScrollState()
            Column(Modifier.weight(1f).navigationBarsPadding().dissolve(bottom = { scroll.canScrollForward }).verticalScroll(scroll).padding(bottom = 24.dp)) {
                ScreenTitle("Modes")
                Note("Of the people you picked, only those you tick get through. The others wait in the Inbox.", Modifier.padding(horizontal = Side, vertical = 8.dp))
                if (on != null) ModeLine(graph, on, Modifier.padding(horizontal = Side))
                Segmented(ModeId.entries.map { it to it.label }, mode, { mode = it }, Modifier.padding(horizontal = Side, vertical = 8.dp))

                Title("Start for")
                FlowRow(Modifier.padding(horizontal = Side), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    lengths.forEach { (minutes, label) ->
                        Chip(label, false, Modifier.semantics { contentDescription = "Start for $label" }, role = Role.Button) {
                            update { it.startFor(mode, minutes, System.currentTimeMillis()) }
                        }
                    }
                    Chip("Until a time", false, role = Role.Button) { ask = Ask.UNTIL }
                }

                Title("Gets through")
                // Private people are never listed here: a mode changes nothing about them.
                val picked = contacts.filter { it.tier == Tier.PICKED }.sortedBy { it.id }
                if (picked.isEmpty()) Note("Pick someone on Home first.", Modifier.padding(horizontal = Side))
                picked.forEach { c ->
                    Tick(c, mode in c.modes) { ticked ->
                        scope.launch {
                            val now = graph.repository.contacts.value.firstOrNull { it.id == c.id } ?: return@launch
                            graph.repository.saveContact(now.copy(modes = if (ticked) now.modes + mode else now.modes - mode))
                        }
                    }
                }
                ToggleRow("Codes and repeat tries", "As they do at other times", rules.othersPass) { pass -> change { it.copy(othersPass = pass) } }

                Title("Every week")
                rules.slots.forEach { slot ->
                    val times = "${time(slot.from)} to ${time(slot.to)}"
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = Side, end = Side - TextReach), verticalAlignment = Alignment.CenterVertically) {
                        RowText(dayNames(slot.days), times, Modifier.weight(1f).padding(end = 12.dp))
                        PlateButton("Remove", Modifier.semantics { contentDescription = "Remove ${dayNames(slot.days)}, $times" }, ButtonTone.TEXT) {
                            change { it.copy(slots = it.slots - slot) }
                        }
                    }
                }
                if (!adding) PlateButton("Add a time", Modifier.padding(horizontal = Side, vertical = 8.dp), ButtonTone.FLAT) { adding = true }
                else Column(Modifier.padding(horizontal = Side, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        weekdays.forEachIndexed { i, name ->
                            Chip(name, i + 1 in days, role = Role.Checkbox) { days = if (i + 1 in days) days - (i + 1) else days + (i + 1) }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlateButton("From ${time(from)}", tone = ButtonTone.FLAT) { ask = Ask.FROM }
                        PlateButton("To ${time(to)}", tone = ButtonTone.FLAT) { ask = Ask.TO }
                    }
                    PlateButton(
                        when {
                            days.isEmpty() -> "Choose a day"
                            from == to -> "Choose two different times"
                            else -> "Save this time"
                        },
                        enabled = days.isNotEmpty() && from != to,
                    ) {
                        val slot = Slot(days.toSet(), from, to)
                        change { it.copy(slots = (it.slots - slot) + slot) }
                        adding = false
                    }
                }
            }
        }
        // Keeps what it showed while it slides away.
        var shown by remember { mutableStateOf(Ask.UNTIL) }
        if (ask != Ask.NONE) shown = ask
        Sheet(ask != Ask.NONE, when (shown) { Ask.FROM -> "From"; Ask.TO -> "To"; else -> "Until" }, { ask = Ask.NONE }) {
            val start = when (shown) { Ask.FROM -> from; Ask.TO -> to; else -> rules.until ?: (17 * 60) }
            TimePick(ask, start, if (shown == Ask.UNTIL) "Start until" else "Set") { minute ->
                when (ask) {
                    Ask.UNTIL -> update { it.startUntil(mode, minute, System.currentTimeMillis()) }
                    Ask.FROM -> from = minute
                    Ask.TO -> to = minute
                    Ask.NONE -> Unit
                }
                ask = Ask.NONE
            }
        }
    }
}

@Composable
private fun Title(text: String) = Heading(text, Modifier.padding(start = Side, end = Side, top = 32.dp, bottom = 8.dp))

@Composable
private fun Tick(contact: Contact, ticked: Boolean, onTick: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(ticked, remember { MutableInteractionSource() }, null, role = Role.Checkbox, onValueChange = onTick)
            .heightIn(min = 56.dp)
            .padding(horizontal = Side, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(contact.name, null, Modifier.weight(1f).padding(end = 16.dp), strong = ticked)
        SocketCheck(ticked, size = 28.dp)
    }
}

/** An hour, a quarter and am or pm. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimePick(key: Any, start: Int, verb: String, onSet: (Int) -> Unit) {
    var hour by remember(key) { mutableStateOf(start / 60 % 12) }
    var minute by remember(key) { mutableStateOf(start % 60) }
    var late by remember(key) { mutableStateOf(start >= 12 * 60) }
    val value = (hour + if (late) 12 else 0) * 60 + minute
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Side, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf(12) + (1..11)).forEach { h ->
                Chip("$h", h % 12 == hour, Modifier.semantics { contentDescription = "Hour $h" }) { hour = h % 12 }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 15, 30, 45).forEach { m ->
                val label = ":%02d".format(m)
                Chip(label, m == minute, Modifier.semantics { contentDescription = "Minute $label" }) { minute = m }
            }
        }
        Segmented(listOf(false to "am", true to "pm"), late, { late = it })
        PlateButton("$verb ${time(value)}", Modifier.fillMaxWidth()) { onSet(value) }
    }
}

private fun time(minute: Int) = "%d:%02d %s".format((minute / 60 + 11) % 12 + 1, minute % 60, if (minute < 12 * 60) "am" else "pm")

private fun dayNames(days: Set<Int>) = when (days) {
    (1..7).toSet() -> "Every day"
    (1..5).toSet() -> "Monday to Friday"
    else -> days.sorted().joinToString { weekdays.getOrElse(it - 1) { "" } }
}
