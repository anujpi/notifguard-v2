package com.anuj.notifguard.ui.screens

import androidx.compose.runtime.Composable
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.ui.components.ToggleRow

/** What still makes a sound from somebody he didn't pick, beside his words. */
@Composable
fun GettingThrough(settings: GuardSettings, update: ((GuardSettings) -> GuardSettings) -> Unit) {
    ToggleRow("Someone keeps trying", "3 messages or 2 missed calls close together", settings.urgentThrough) { on ->
        update { it.copy(urgentThrough = on) }
    }
    ToggleRow("One-time codes", "Pings for codes, and for any business text, unread", settings.codesThrough) { on ->
        update { it.copy(codesThrough = on) }
    }
}
