package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Column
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
import com.anuj.notifguard.ui.components.Choice
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.LinkRow
import com.anuj.notifguard.ui.components.PickOne
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.coverStatusBar
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlinx.coroutines.launch

@Composable
private fun Section(title: String) {
    Heading(title, Modifier.padding(start = Side, end = Side, top = 32.dp, bottom = 8.dp))
}

@Composable
fun SettingsScreen(graph: AppGraph, go: (String) -> Unit) {
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    fun update(change: (GuardSettings) -> GuardSettings) {
        scope.launch { graph.repository.updateSettings(change) }
    }
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().coverStatusBar { scroll.value.toFloat() }.verticalScroll(scroll).statusBarsPadding()) {
        // Where the Inbox has its title, in the same size: both tabs say their word below already.
        Text(
            "Settings",
            Modifier.padding(start = Side, top = 19.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineLarge,
            color = LocalBoard.current.ink,
        )
        Section("Everyone else")
        PickOne(
            listOf(
                Choice(OthersMode.SILENCE, "Leave in the shade", "Still there, without a sound"),
                Choice(OthersMode.TUCK_AWAY, "Move to the Quiet box", "Kept in this app instead"),
            ),
            settings.othersMode,
            { mode -> update { it.copy(othersMode = mode) } },
        )
        val allowed = settings.allowedPackages.size
        Spacer(Modifier.height(20.dp))
        LinkRow("Allowed apps", "For banking or delivery", value = if (allowed == 0) "None" else "$allowed") { go(Routes.APPS) }
        ToggleRow("Alarms and reminders", "They still sound, calendar events too", settings.allowReminders) { on ->
            update { it.copy(allowReminders = on) }
        }

        Section("Banners")
        ToggleRow("Show banners", "A banner at the top of the screen", settings.bannersOn) { on ->
            update { it.copy(bannersOn = on) }
        }
        ToggleRow("Skip if the app pops up", "One message, one banner", settings.skipBannerWhenAppPopsUp) { on ->
            update { it.copy(skipBannerWhenAppPopsUp = on) }
        }

        Section("Private messages")
        PickOne(
            listOf(
                Choice(PrivateReveal.ANIMATION_ONLY, "Animation only", "No words on screen"),
                Choice(PrivateReveal.TAP_TO_PEEK, "Tap to read", "Tap the animation to see the words"),
                Choice(PrivateReveal.SHOW_MESSAGE, "Show the message", "The words at once. Only Marble, Cat and Sloth play with them"),
            ),
            settings.privateReveal,
            { reveal -> update { it.copy(privateReveal = reveal) } },
        )
        ToggleRow("Keep a count in the shade", "First letter and how many, no words", settings.privateInShade) { on ->
            update { it.copy(privateInShade = on) }
        }

        Section("This app")
        LinkRow("Run setup again", "Access, battery and other apps") { go(Routes.SETUP) }
        LinkRow("Debug log", "See what notifications contain", value = if (settings.debugLogging) "On" else null) { go(Routes.DEBUG) }
        Spacer(Modifier.height(TabBarSpace))
    }
}
