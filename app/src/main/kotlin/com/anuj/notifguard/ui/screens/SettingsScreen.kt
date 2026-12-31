package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import com.anuj.notifguard.ui.components.Hairline
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.LinkRow
import com.anuj.notifguard.ui.components.RadioRow
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.ToggleRow
import kotlinx.coroutines.launch

@Composable
private fun Section(title: String) {
    Hairline(Modifier.padding(horizontal = Side, vertical = 12.dp))
    Heading(title, Modifier.padding(horizontal = Side, vertical = 8.dp))
}

@Composable
fun SettingsScreen(graph: AppGraph, go: (String) -> Unit) {
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    fun update(change: (GuardSettings) -> GuardSettings) {
        scope.launch { graph.repository.updateSettings(change) }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()) {
        Spacer(Modifier.height(28.dp))
        ScreenTitle("Settings")
        Section("Everyone else")
        RadioRow("Keep silently", "Their notifications stay in the shade, with no sound.", settings.othersMode == OthersMode.SILENCE) {
            update { it.copy(othersMode = OthersMode.SILENCE) }
        }
        RadioRow("Tuck away", "Taken out of the shade and kept in the quiet box.", settings.othersMode == OthersMode.TUCK_AWAY) {
            update { it.copy(othersMode = OthersMode.TUCK_AWAY) }
        }
        val allowed = settings.allowedPackages.size
        LinkRow("Apps that may still ping", "Banking, delivery, anything urgent", value = if (allowed == 0) "None" else "$allowed") { go(Routes.APPS) }
        ToggleRow("Alarms and reminders", "Calendar events and reminders still sound.", settings.allowReminders) { on ->
            update { it.copy(allowReminders = on) }
        }

        Section("Banners")
        ToggleRow("Show banners", "A card at the top with who wrote, and where.", settings.bannersOn) { on ->
            update { it.copy(bannersOn = on) }
        }
        ToggleRow("Skip if the app pops up", "Avoids two cards for one message.", settings.skipBannerWhenAppPopsUp) { on ->
            update { it.copy(skipBannerWhenAppPopsUp = on) }
        }

        Section("Private messages")
        listOf(
            Triple(PrivateReveal.ANIMATION_ONLY, "Animation only", "A light at the top. No words."),
            Triple(PrivateReveal.TAP_TO_PEEK, "Tap to peek", "Words show only when you tap the light."),
            Triple(PrivateReveal.SHOW_MESSAGE, "Show the message", "Words arrive with the light."),
        ).forEach { (value, title, detail) ->
            RadioRow(title, detail, settings.privateReveal == value) { update { it.copy(privateReveal = value) } }
        }

        Section("This app")
        LinkRow("Run setup again", "Access and the steps in your other apps") { go(Routes.SETUP) }
        LinkRow("Debug log", "See what notifications contain", value = if (settings.debugLogging) "On" else null) { go(Routes.DEBUG) }
        Spacer(Modifier.navigationBarsPadding().height(TabBarSpace))
    }
}
