package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Confirm
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlinx.coroutines.launch

/** In Home's place while what was saved is lost: it must not pass for a fresh app. */
@Composable
fun DamagedScreen(graph: AppGraph, bring: () -> Unit) {
    val scope = rememberCoroutineScope()
    val open by graph.repository.locked.collectAsStateWithLifecycle()
    val ink = LocalBoard.current.ink
    var asking by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Side).padding(top = 86.dp, bottom = 24.dp)) {
            Text(
                if (open) "Everyone can reach you" else "Something is missing",
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.displayMedium.copy(lineBreak = LineBreak.Heading),
                color = ink,
            )
            Text("What NotifGuard saved is damaged", Modifier.padding(top = 20.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = ink)
            Note((if (open) "It can't be read, so nothing is held back." else "Somebody you picked or hid may be gone. The rest works as before.") + " It is set aside on this phone, not deleted.", Modifier.padding(top = 4.dp))
            PlateButton("Bring back from a file", Modifier.fillMaxWidth().padding(top = 28.dp), onClick = bring)
            PlateButton("Start over", Modifier.padding(top = 12.dp), ButtonTone.FLAT) { asking = true }
        }
        Confirm(asking, "Start over?", "You carry on with what could be read, and may have to pick your people again.", "Start over", {
            asking = false
            scope.launch { graph.repository.clearDamaged() }
        }) { asking = false }
    }
}
