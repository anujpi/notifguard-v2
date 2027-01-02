package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.core.PrivateReveal
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.TabBarSpace
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Choice
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.LinkRow
import com.anuj.notifguard.ui.components.PickOne
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TextReach
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.coverStatusBar
import com.anuj.notifguard.service.ProofRecord
import androidx.compose.ui.platform.LocalContext
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlinx.coroutines.launch

@Composable
private fun Section(title: String) {
    Heading(title, Modifier.padding(start = Side, end = Side, top = 32.dp, bottom = 8.dp))
}

@Composable
fun SettingsScreen(graph: AppGraph, go: (String) -> Unit) {
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val newer by graph.updates.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    fun update(change: (GuardSettings) -> GuardSettings) {
        scope.launch { graph.repository.updateSettings(change) }
    }
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().coverStatusBar { scroll.value.toFloat() }.verticalScroll(scroll).statusBarsPadding()) {
        // Where the Inbox has its title, in the same size: both tabs say their word below already.
        Row(Modifier.fillMaxWidth().padding(end = Side - TextReach)) {
            Text(
                "Settings",
                Modifier.weight(1f).alignByBaseline().padding(start = Side, top = 19.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineLarge,
                color = LocalBoard.current.ink,
            )
            // Beside the title, as the Quiet box is in the Inbox: a row of its own would push Settings past two screens.
            PlateButton("Modes", Modifier.alignByBaseline(), ButtonTone.TEXT) { go(Routes.MODES) }
        }
        Section("Everyone else")
        Switchboard(settings.othersMode, { mode -> update { it.copy(othersMode = mode) } }, Modifier.padding(top = 4.dp)) { update { it.copy(pulledRest = true) } }
        if (!settings.pulledRest) Note("Pull the plug across, or tap a place.", Modifier.padding(start = Side, end = Side, top = 12.dp))
        Spacer(Modifier.height(20.dp))
        LinkRow("App by app", "Each app has a cord of its own") { go(Routes.APPS) }
        LinkRow("What else gets through", whatElse(settings)) { go(Routes.THROUGH) }

        Section("Banners")
        ToggleRow("Show banners", "A banner at the top of the screen", settings.bannersOn) { on ->
            update { it.copy(bannersOn = on) }
        }
        ToggleRow("No double banners", "Skips ours if the app shows one", settings.skipBannerWhenAppPopsUp) { on ->
            update { it.copy(skipBannerWhenAppPopsUp = on) }
        }
        LinkRow("Quick replies", "Short answers, one tap away", value = settings.answers.size.takeIf { it > 0 }?.toString()) {
            go(Routes.REPLIES)
        }

        Section("Private messages")
        PickOne(
            listOf(
                Choice(PrivateReveal.ANIMATION_ONLY, "Animation only", "No words on screen"),
                Choice(PrivateReveal.TAP_TO_PEEK, "Tap to read", "Tap the animation to see the words"),
                Choice(PrivateReveal.SHOW_MESSAGE, "Show the message", "At once. Plug in, Wind and Draw don't play"),
            ),
            settings.privateReveal,
            { reveal -> update { it.copy(privateReveal = reveal) } },
        )
        ToggleRow("Keep a count in the shade", "First letter and how many, no words", settings.privateInShade) { on ->
            update { it.copy(privateInShade = on) }
        }
        ToggleRow("Show on the lock screen", "Says one came, not from whom", settings.privateOnLock) { on ->
            update { it.copy(privateOnLock = on) }
        }

        Section("This app")
        StopsRow { go(Routes.SETUP) }
        LinkRow("Run setup again", ProofRecord(LocalContext.current).line() ?: "Access, other apps, and proof that it works") { go(Routes.SETUP) }
        LinkRow("Save and bring back", "Who you picked and your settings, as a file") { go(Routes.BACKUP) }
        ShortRow("Debug log", value = if (settings.debugLogging) "On" else null) { go(Routes.DEBUG) }
        ShortRow("Updates and feedback", newer.release?.version) { go(Routes.FEEDBACK) }
        Spacer(Modifier.height(TabBarSpace))
    }
}
