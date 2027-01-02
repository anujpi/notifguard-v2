package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.ui.LocalInstalledApps
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.Sheet
import com.anuj.notifguard.ui.components.Side

/** What the other apps must stop showing by themselves, for private messages to stay unseen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OriginalsSheet(graph: AppGraph, visible: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    val installed = LocalInstalledApps.current.map { it.packageName }.toSet()
    val apps = listOfNotNull(
        AppNames.WHATSAPP.takeIf { it in installed },
        AppNames.WHATSAPP_BUSINESS.takeIf { it in installed },
        AppNames.INSTAGRAM.takeIf { it in installed },
        listOf(AppNames.SAMSUNG_DIALER, AppNames.GOOGLE_DIALER).firstOrNull { it in installed },
    )
    var visited by rememberSaveable { mutableStateOf(emptyList<String>().toTypedArray()) }
    Sheet(visible, "Hide the originals", onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Side)) {
            Note("In each app below, open its message notifications and turn off Pop-up. Set Lock screen to hide content. Then a private message can't flash past before it is taken away. Android's Notification history, if on in your phone's settings, may still keep what they wrote.")
            FlowRow(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                apps.forEach { app ->
                    PlateButton(AppNames.label(app), tone = ButtonTone.FLAT, glyph = if (app in visited) Glyph.CHECK else null) {
                        visited = (visited + app).distinct().toTypedArray()
                        runCatching { context.startActivity(graph.access.notificationSettingsIntent(app)) }
                    }
                }
            }
        }
    }
}
