package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.service.Release
import com.anuj.notifguard.service.UpdateState
import com.anuj.notifguard.service.Updates
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.ToggleRow
import com.anuj.notifguard.ui.theme.LocalBoard

/** The new version there is, whatever has been done about it, or null. */
internal val UpdateState.release: Release? get() = when (this) {
    is UpdateState.Found -> release
    is UpdateState.Loading -> release
    is UpdateState.Ready -> release
    is UpdateState.Failed -> release
    else -> null
}

/** Looking for a new version, getting it and handing it to Android. */
@Composable
internal fun UpdateSection(updates: Updates) {
    val context = LocalContext.current
    val state by updates.state.collectAsStateWithLifecycle()
    val auto by updates.auto.collectAsStateWithLifecycle()
    var asked by remember { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = Side, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Note(
            when (val now = state) {
                UpdateState.Unknown -> "New versions come from GitHub."
                UpdateState.Looking -> "Looking"
                UpdateState.Newest -> "There is nothing newer than what you have."
                is UpdateState.Found -> "NotifGuard ${now.release.version} is out"
                is UpdateState.Loading -> "Downloading ${now.release.version}, ${now.percent} %"
                is UpdateState.Ready ->
                    if (asked && !updates.mayInstall()) "Allow NotifGuard to install apps, then come back and tap Install." else "NotifGuard ${now.release.version} is ready"
                is UpdateState.Failed -> now.why
            },
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = LocalBoard.current.ink,
        )
        val wide = Modifier.fillMaxWidth()
        when (val now = state) {
            UpdateState.Looking, is UpdateState.Loading -> Unit
            is UpdateState.Found -> PlateButton("Download", wide) { updates.download() }
            is UpdateState.Ready -> PlateButton("Install", wide) {
                asked = true
                updates.installIntent()?.let { runCatching { context.startActivity(it) } }
            }
            is UpdateState.Failed -> PlateButton("Try again", wide) { if (now.release != null) updates.download() else updates.look() }
            else -> PlateButton("Check for a new version", wide, ButtonTone.FLAT) { updates.look() }
        }
    }
    ToggleRow("Check once a day", "When you open the app", auto) { updates.setAuto(it) }
    Note(
        "This is all NotifGuard uses the internet for. It only asks GitHub, which sees your internet address as any site does. Nothing about your people, messages or phone is sent.",
        Modifier.padding(horizontal = Side, vertical = 8.dp),
    )
}
