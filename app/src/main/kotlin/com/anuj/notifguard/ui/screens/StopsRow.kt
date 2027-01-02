package com.anuj.notifguard.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.service.Flight
import com.anuj.notifguard.service.StopLine
import com.anuj.notifguard.ui.components.LinkRow
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How often it stopped of late, and nothing where it didn't. */
@Composable
fun StopsRow(setUp: () -> Unit) {
    val context = LocalContext.current
    val line by produceState<StopLine?>(null, context) {
        value = withContext(Dispatchers.Default) { runCatching { Flight.line(context) }.getOrNull() }
    }
    StopsLine(line ?: return, setUp)
}

@Composable
fun StopsLine(line: StopLine, setUp: () -> Unit) {
    // Only the phone's doing has something for him to change.
    if (line.phone) {
        LinkRow(line.said, line.fix, onClick = setUp)
    } else {
        Column(Modifier.fillMaxWidth().padding(horizontal = Side, vertical = 10.dp)) {
            Note(line.said, color = LocalBoard.current.ink)
            Note(line.fix)
        }
    }
}
