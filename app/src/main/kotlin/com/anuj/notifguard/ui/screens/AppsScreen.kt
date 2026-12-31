package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.ui.components.Field
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.components.TopBar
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
        ScreenTitle("Still allowed")
        Note("These apps make their usual sound, even while you're quiet.", Modifier.padding(horizontal = Side, vertical = 8.dp))
        Field(query, { query = it }, "Search apps", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        if (shown.isEmpty()) Note("No app by that name.", Modifier.padding(Side))
        LazyColumn(Modifier.weight(1f).navigationBarsPadding(), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(shown, key = { it.packageName }) { app ->
                ToggleRow(app.label, null, app.packageName in settings.allowedPackages) { on ->
                    scope.launch {
                        graph.repository.updateSettings {
                            it.copy(allowedPackages = if (on) it.allowedPackages + app.packageName else it.allowedPackages - app.packageName)
                        }
                    }
                }
            }
        }
    }
}
