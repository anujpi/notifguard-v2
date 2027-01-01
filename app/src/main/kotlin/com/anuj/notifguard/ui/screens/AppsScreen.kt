package com.anuj.notifguard.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.InstalledApp
import com.anuj.notifguard.ui.LocalInstalledApps
import com.anuj.notifguard.ui.components.AppIcon
import com.anuj.notifguard.ui.components.Field
import com.anuj.notifguard.ui.components.dissolve
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.TAIL
import com.anuj.notifguard.ui.components.TAIL_WIDTH
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.components.drawPlug
import com.anuj.notifguard.ui.components.drawSocket
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.WhiteCord
import com.anuj.notifguard.ui.theme.moving
import kotlinx.coroutines.launch

@Composable
fun AppsScreen(graph: AppGraph, back: () -> Unit) {
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    val apps = LocalInstalledApps.current
    // Sorted on entry and on a new search only, so a row doesn't jump away from the finger that switched it.
    val pinned = remember(query) { settings.allowedPackages }
    val (first, rest) = apps.filter { it.label.contains(query.trim(), ignoreCase = true) }.partition { it.packageName in pinned }
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(back)
        val list = rememberLazyListState()
        LazyColumn(Modifier.weight(1f).navigationBarsPadding().dissolve(bottom = { list.canScrollForward }), list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                ScreenTitle("Allowed apps")
                Note(allowedLine(settings.allowedPackages.size), Modifier.padding(horizontal = Side, vertical = 8.dp))
                Field(query, { query = it }, "Search apps", Modifier.padding(horizontal = Side, vertical = 8.dp))
                if (apps.isNotEmpty() && first.isEmpty() && rest.isEmpty()) Note("No app by that name.", Modifier.padding(Side))
            }
            fun rows(heading: String?, apps: List<InstalledApp>) {
                if (heading != null) item(key = heading) {
                    Heading(heading, Modifier.padding(start = Side, end = Side, top = 32.dp, bottom = 8.dp))
                }
                items(apps, key = { it.packageName }) { app ->
                    val on = app.packageName in settings.allowedPackages
                    AppRow(app, on) {
                        scope.launch {
                            graph.repository.updateSettings { s ->
                                s.copy(allowedPackages = if (on) s.allowedPackages - app.packageName else s.allowedPackages + app.packageName)
                            }
                        }
                    }
                }
            }
            rows("Allowed".takeIf { first.isNotEmpty() }, first)
            // "Else" only makes sense under the first group.
            rows("Everything else".takeIf { first.isNotEmpty() && rest.isNotEmpty() }, rest)
        }
    }
}

/** The three are about as long, so the rows below don't move when the count changes. */
private fun allowedLine(count: Int) = when (count) {
    0 -> "No app makes its usual sound while the guard is on."
    1 -> "1 app makes its usual sound while the guard is on."
    else -> "$count apps make their usual sound while the guard is on."
}

private val PluggedWidth = 51.dp

/** An allowed app has its cord in from the edge of the page; the others have an empty socket. */
@Composable
private fun PluggedIn(on: Boolean, toggle: () -> Unit) {
    val board = LocalBoard.current
    // 0 seated, 1 drawn out past the edge.
    val out = animateFloatAsState(if (on) 0f else 1f, moving(tween(200, easing = FastOutSlowInEasing)), label = "plug")
    val haptic = LocalHapticFeedback.current
    var pulled by remember { mutableFloatStateOf(0f) }
    val far = with(LocalDensity.current) { 18.dp.toPx() }
    val pull = rememberDraggableState { pulled = (pulled + it).coerceAtLeast(0f) }
    Spacer(
        Modifier.size(PluggedWidth, 48.dp).draggable(
            pull,
            Orientation.Horizontal,
            enabled = on,
            onDragStopped = {
                if (pulled > far) {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    toggle()
                }
                // From wherever it is the rest is drawn by the row's own slide.
                animate(pulled, 0f) { now, _ -> pulled = now }
            },
        ).clipToBounds().drawWithCache {
            val dp = 1.dp.toPx()
            val unit = 0.55f * dp
            val stroke = CordStroke(TAIL_WIDTH * unit, StrokeCap.Butt)
            val cord = Path()
            val socket = Offset(14 * dp, size.height / 2)
            onDrawBehind {
                drawSocket(socket, 13 * dp, board.line)
                if (out.value >= 1f) return@onDrawBehind
                val x = socket.x + out.value * (size.width - socket.x + 12 * dp) + pulled
                cord.rewind()
                cord.moveTo(x + (TAIL - 3) * unit, socket.y)
                cord.lineTo(maxOf(size.width, x + TAIL * unit) + 4 * dp, socket.y)
                drawCord(cord, WhiteCord, stroke, lift = 0f)
                drawPlug(Offset(x, socket.y), WhiteCord, unit, seated = x - socket.x < 6 * dp)
            }
        },
    )
}

@Composable
private fun AppRow(app: InstalledApp, allowed: Boolean, toggle: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(allowed, remember { MutableInteractionSource() }, null, role = Role.Checkbox) {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                toggle()
            }
            .heightIn(min = 64.dp)
            .padding(start = Side),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app.packageName, app.label, size = 36.dp)
        Text(
            app.label,
            Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp),
            style = if (allowed) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            color = LocalBoard.current.ink,
        )
        PluggedIn(allowed, toggle)
    }
}
