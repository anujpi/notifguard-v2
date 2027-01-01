package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.ui.components.Field
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import androidx.compose.ui.text.font.FontWeight
import com.anuj.notifguard.ui.components.PlugAndCord
import com.anuj.notifguard.ui.components.PlugState
import com.anuj.notifguard.ui.theme.WhiteCord
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlinx.coroutines.launch

@Composable
fun AppsScreen(graph: AppGraph, back: () -> Unit) {
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    // Order is fixed on entry so a row doesn't jump away from the finger that switched it.
    val apps = remember { graph.access.launchableApps().sortedBy { it.packageName !in settings.allowedPackages } }
    val shown = apps.filter { it.label.contains(query.trim(), ignoreCase = true) }
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(back)
        LazyColumn(Modifier.weight(1f).navigationBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                ScreenTitle("Allowed apps")
                Note(allowedLine(settings.allowedPackages.size), Modifier.padding(horizontal = Side, vertical = 8.dp))
                Field(query, { query = it }, "Search apps", Modifier.padding(horizontal = Side, vertical = 8.dp))
                if (shown.isEmpty()) Note("No app by that name.", Modifier.padding(Side))
            }
            items(shown, key = { it.packageName }) { app ->
                val on = app.packageName in settings.allowedPackages
                AppRow(app.label, on) {
                    scope.launch {
                        graph.repository.updateSettings { s ->
                            s.copy(allowedPackages = if (on) s.allowedPackages - app.packageName else s.allowedPackages + app.packageName)
                        }
                    }
                }
            }
        }
    }
}

private fun allowedLine(count: Int) = when (count) {
    0 -> "No app gets through yet. Tap the ones that may make their usual sound while the guard is on."
    1 -> "1 app makes its usual sound while the guard is on. The rest stay quiet."
    else -> "$count apps make their usual sound while the guard is on. The rest stay quiet."
}

/** An app that gets through has a cord in from the edge, like a person. The rest are small and step back. */
@Composable
private fun AppRow(name: String, allowed: Boolean, toggle: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(allowed, remember { MutableInteractionSource() }, null, role = Role.Checkbox) {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                toggle()
            }
            .heightIn(min = 56.dp)
            .padding(start = Side),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            name,
            Modifier.weight(1f).padding(top = 12.dp, bottom = 12.dp, end = 16.dp),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (allowed) FontWeight.Bold else FontWeight.Medium),
            color = if (allowed) LocalBoard.current.ink else LocalBoard.current.sub,
        )
        PlugAndCord(WhiteCord, if (allowed) PlugState.IN else PlugState.NONE)
    }
}
