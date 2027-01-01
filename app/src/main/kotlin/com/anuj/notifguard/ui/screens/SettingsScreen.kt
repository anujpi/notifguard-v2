package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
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
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.GlyphIcon
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PickOne
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.coverStatusBar
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlinx.coroutines.launch

@Composable
private fun Section(title: String) {
    Heading(title, Modifier.padding(start = Side, end = Side, top = 32.dp, bottom = 8.dp))
}

/** LinkRow, with the chevron's ink ending on the edge like every other control, not the air around it. */
@Composable
private fun PlainLink(title: String, detail: String, value: String? = null, onClick: () -> Unit) {
    val board = LocalBoard.current
    Row(
        Modifier.fillMaxWidth().pressable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = Side, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = board.ink)
            Note(detail)
        }
        if (value != null) Text(value, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium, color = board.ink)
        // The glyph's ink stops this far inside its 20 dp box.
        GlyphIcon(Glyph.NEXT, Modifier.padding(start = 6.dp).offset(x = 5.6.dp), board.sub, 20.dp)
    }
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
        Spacer(Modifier.height(28.dp))
        ScreenTitle("Settings")
        Section("Everyone else")
        PickOne(
            listOf(
                Choice(OthersMode.SILENCE, "Leave in the shade", "They stay there, with no sound."),
                Choice(OthersMode.TUCK_AWAY, "Move to the Quiet box", "Kept in the app, not the shade."),
            ),
            settings.othersMode,
            { mode -> update { it.copy(othersMode = mode) } },
        )
        val allowed = settings.allowedPackages.size
        Spacer(Modifier.height(20.dp))
        PlainLink("Allowed apps", "For banking or delivery", value = if (allowed == 0) "None" else "$allowed") { go(Routes.APPS) }
        ToggleRow("Alarms and reminders", "Calendar events count too.", settings.allowReminders) { on ->
            update { it.copy(allowReminders = on) }
        }

        Section("Banners")
        ToggleRow("Show banners", "A banner at the top of the screen", settings.bannersOn) { on ->
            update { it.copy(bannersOn = on) }
        }
        ToggleRow("Skip if the app pops up", "So one message shows once.", settings.skipBannerWhenAppPopsUp) { on ->
            update { it.copy(skipBannerWhenAppPopsUp = on) }
        }

        Section("Private messages")
        PickOne(
            listOf(
                Choice(PrivateReveal.ANIMATION_ONLY, "Animation only", "It plays at the top. No words."),
                Choice(PrivateReveal.TAP_TO_PEEK, "Tap to read", "Tap the animation for the words."),
                Choice(PrivateReveal.SHOW_MESSAGE, "Show the message", "Words arrive with the animation."),
            ),
            settings.privateReveal,
            { reveal -> update { it.copy(privateReveal = reveal) } },
        )

        Section("This app")
        PlainLink("Run setup again", "Access, battery and other apps") { go(Routes.SETUP) }
        PlainLink("Debug log", "See what notifications contain", value = if (settings.debugLogging) "On" else null) { go(Routes.DEBUG) }
        Spacer(Modifier.height(TabBarSpace))
    }
}
