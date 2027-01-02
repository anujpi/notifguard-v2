package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.LinkRow
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.dissolve
import kotlinx.coroutines.launch

/** Everything that still makes a sound from somebody he did not pick. */
@Composable
fun ThroughScreen(graph: AppGraph, back: () -> Unit, go: (String) -> Unit) {
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    fun update(change: (GuardSettings) -> GuardSettings) {
        scope.launch { graph.repository.updateSettings(change) }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar(back)
        val scroll = rememberScrollState()
        Column(Modifier.weight(1f).navigationBarsPadding().dissolve(bottom = { scroll.canScrollForward }).verticalScroll(scroll).padding(bottom = 24.dp)) {
            // So that "through" never stands alone.
            ScreenTitle("What else gets\u00A0through")
            Note("From people you didn't pick.", Modifier.padding(horizontal = Side, vertical = 8.dp))
            LinkRow("Words that get through", "From anyone, even a silent group", value = settings.words.size.takeIf { it > 0 }?.toString()) {
                go(Routes.WORDS)
            }
            GettingThrough(settings, ::update)
            ToggleRow("Alarms and reminders", "They still sound, calendar events too", settings.allowReminders) { on ->
                update { it.copy(allowReminders = on) }
            }
            // Here and not in Settings, which keeps to two screens.
            ToggleRow("Due date reminders", "Exams and deadlines found in messages", settings.dueDates) { on ->
                update { it.copy(dueDates = on) }
            }
            Heading("Can't wait", Modifier.padding(horizontal = Side).padding(top = 32.dp, bottom = 8.dp))
            ToggleRow("At the door", "A delivery or cab that is nearly here", settings.atDoor) { on ->
                update { it.copy(atDoor = on) }
            }
            ToggleRow("Money out", "Pings for bank alerts and any business text, unread", settings.moneyOut) { on ->
                update { it.copy(moneyOut = on) }
            }
            var banks by remember { mutableStateOf(graph.access.bankApps()) }
            LifecycleResumeEffect(Unit) {
                banks = graph.access.bankApps()
                onPauseOrDispose {}
            }
            val context = LocalContext.current
            LinkRow("Bank apps", banks) {
                graph.access.blockingBanks()
                runCatching { context.startActivity(graph.access.notificationAccessIntent()) }
            }
            Note("A blocked app still shows, silently. Block your messages or mail app there too and Raku sees nothing in it, so nobody in it can ring.", Modifier.padding(horizontal = Side, vertical = 8.dp))
        }
    }
}

/** What is on, in the few words Settings has room for. */
internal fun whatElse(settings: GuardSettings): String = listOfNotNull(
    settings.words.size.takeIf { it > 0 }?.let { if (it == 1) "1 word" else "$it words" },
    "repeats".takeIf { settings.urgentThrough },
    "codes".takeIf { settings.codesThrough },
    "reminders".takeIf { settings.allowReminders },
    "door".takeIf { settings.atDoor },
    "money".takeIf { settings.moneyOut },
).joinToString().replaceFirstChar(Char::uppercase).ifEmpty { "Nothing" }
