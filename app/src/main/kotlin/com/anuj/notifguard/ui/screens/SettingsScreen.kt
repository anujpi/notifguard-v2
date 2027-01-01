package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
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
import com.anuj.notifguard.ui.components.PlugChoice
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.coverStatusBar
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
    Column(Modifier.fillMaxSize().coverStatusBar { scroll.value > 0 }.verticalScroll(scroll).statusBarsPadding()) {
        Spacer(Modifier.height(28.dp))
        ScreenTitle("Settings")
        Section("Everyone else")
        PlugChoice(
            listOf(
                Choice(OthersMode.SILENCE, "Leave in the shade", "Their notifications stay there, with no sound."),
                Choice(OthersMode.TUCK_AWAY, "Move to the Quiet box", "Taken out of the shade and kept in the app."),
            ),
            settings.othersMode,
            { mode -> update { it.copy(othersMode = mode) } },
        )
        val allowed = settings.allowedPackages.size
        LinkRow("Allowed apps", "Banking, delivery, anything urgent", value = if (allowed == 0) "None" else "$allowed") { go(Routes.APPS) }
        ToggleRow("Alarms and reminders", "Calendar events and reminders still sound.", settings.allowReminders) { on ->
            update { it.copy(allowReminders = on) }
        }

        Section("Banners")
        ToggleRow("Show banners", "A plate at the top with who wrote, and where.", settings.bannersOn) { on ->
            update { it.copy(bannersOn = on) }
        }
        ToggleRow("Skip if the app pops up", "Avoids two banners for one message.", settings.skipBannerWhenAppPopsUp) { on ->
            update { it.copy(skipBannerWhenAppPopsUp = on) }
        }

        Section("Private messages")
        PlugChoice(
            listOf(
                Choice(PrivateReveal.ANIMATION_ONLY, "Animation only", "It plays at the top. No words."),
                Choice(PrivateReveal.TAP_TO_PEEK, "Tap to read", "Words show only when you tap the animation."),
                Choice(PrivateReveal.SHOW_MESSAGE, "Show the message", "Words arrive with the animation."),
            ),
            settings.privateReveal,
            { reveal -> update { it.copy(privateReveal = reveal) } },
        )

        Section("This app")
        LinkRow("Run setup again", "Access and the steps in your other apps") { go(Routes.SETUP) }
        LinkRow("Debug log", "See what notifications contain", value = if (settings.debugLogging) "On" else null) { go(Routes.DEBUG) }
        Spacer(Modifier.height(TabBarSpace))
    }
}
