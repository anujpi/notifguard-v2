package com.anuj.notifguard.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.InstalledApp
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.AppWay
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.ui.LocalInstalledApps
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.components.AppIcon
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.Field
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.LinkRow
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.RowText
import com.anuj.notifguard.ui.components.ScreenTitle
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TAIL
import com.anuj.notifguard.ui.components.TAIL_WIDTH
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.dissolve
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.components.drawPlug
import com.anuj.notifguard.ui.components.drawSocket
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.WhiteCord
import com.anuj.notifguard.ui.theme.moving
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Every app and where its wire goes. Who was picked comes through wherever that is; they are kept from here too. */
@Composable
fun AppsScreen(graph: AppGraph, back: () -> Unit, go: (String) -> Unit) {
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val apps = LocalInstalledApps.current
    // Sorted on entry and on a new search only, so a row doesn't jump away from the finger that moved it.
    val moved = remember(query) { settings.allowedPackages + settings.appModes.keys }
    val found = apps.filter { it.label.contains(query.trim(), ignoreCase = true) }
    val (talk, others) = found.partition { it.packageName in Talk || it.packageName in AppNames.mail }
    val (first, rest) = others.partition { it.packageName in moved }
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(back)
        val list = rememberLazyListState()
        LazyColumn(Modifier.weight(1f).navigationBarsPadding().dissolve(bottom = { list.canScrollForward }), list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                ScreenTitle("App by app")
                Note("Pull an app's plug to where it should go. Anyone you keep still reaches you.", Modifier.padding(horizontal = Side, vertical = 8.dp))
                Field(query, { query = it }, "Search apps", Modifier.padding(horizontal = Side, vertical = 8.dp))
                if (apps.isNotEmpty() && found.isEmpty()) Note("No app by that name.", Modifier.padding(Side))
            }
            if (found.isNotEmpty()) stickyHeader { Places() }
            fun rows(heading: String, apps: List<InstalledApp>) {
                if (apps.isEmpty()) return
                item(key = heading) { Heading(heading, Modifier.padding(start = Side, end = Side, top = 20.dp, bottom = 4.dp)) }
                items(apps, key = { it.packageName }) { app ->
                    val name = app.packageName
                    AppRow(
                        app, settings.way(name),
                        if (name in Talk) contacts.filter { it.reaches(name) } else null,
                        open == name, { open = if (open == name) null else name }, go,
                    ) { way -> scope.launch { graph.repository.updateSettings { it.with(name, way) } } }
                }
            }
            rows("Chats, SMS and email", talk)
            rows("Moved by you", first)
            rows("Every other app", rest)
        }
    }
}

/** Where a person can be told apart from the rest. */
private val Talk = AppNames.chat + AppNames.phone + AppNames.sms

/** Never the private ones: this page isn't locked. */
private fun Contact.reaches(app: String) =
    enabled && tier == Tier.PICKED && handles.any { AppNames.handleApplies(it, app, tier) }

private val Ways = listOf(AppWay.SOUND to "Sound", AppWay.SHADE to "Shade", AppWay.QUIET to "Quiet")
private val Slot = 48.dp
private val End = 12.dp

/** What the three sockets below are, kept in sight. */
@Composable
private fun Places() {
    val board = LocalBoard.current
    // Each word has only its socket's width.
    val scale = LocalDensity.current.fontScale
    val small = MaterialTheme.typography.labelSmall.let { it.copy(fontSize = it.fontSize * minOf(1f, 1.2f / scale), letterSpacing = 0.sp) }
    Row(Modifier.fillMaxWidth().background(board.ground).padding(start = Side, end = End, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Where it goes", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = board.sub, maxLines = 1)
        for ((_, name) in Ways) Text(
            name, Modifier.width(Slot).clearAndSetSemantics {},
            style = small, color = board.ink, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
        )
    }
}

/** An app, its wire running from its icon to one of three sockets. Tapping the name shows who is kept there. */
@Composable
private fun AppRow(app: InstalledApp, way: AppWay, kept: List<Contact>?, open: Boolean, toggle: () -> Unit, go: (String) -> Unit, move: (AppWay) -> Unit) {
    val board = LocalBoard.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val index = Ways.indexOfFirst { it.first == way }
    val now by rememberUpdatedState(index)
    // Which socket, in between while it moves. And how far out of it, 0 to 1.
    val at = remember { Animatable(index.toFloat()) }
    val out = remember { Animatable(0f) }
    var held by remember { mutableStateOf(false) }
    val slide = moving<Float>(tween(220, easing = FastOutSlowInEasing))
    LaunchedEffect(index, held) { if (!held) at.animateTo(index.toFloat(), slide) }
    fun choose(to: Int) {
        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        if (to != now) move(Ways[to].first)
    }
    Column {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 76.dp).drawWithCache {
                val dp = 1.dp.toPx()
                val unit = 0.45f * dp
                val stroke = CordStroke(TAIL_WIDTH * unit)
                val cord = Path()
                val y = (size.height - 16 * dp) / 2
                val slot = Slot.toPx()
                val left = size.width - End.toPx() - slot * 2.5f
                val run = size.height - 8 * dp
                val from = Side.toPx() + 18 * dp
                onDrawBehind {
                    for (i in 0..2) drawSocket(Offset(left + i * slot, y), 12 * dp, board.line)
                    val off = at.value - at.value.roundToInt()
                    val pulled = maxOf(out.value, (abs(off) * 4).coerceAtMost(1f))
                    val seat = Offset(left + at.value * slot, y + pulled * 7 * dp)
                    val tail = seat.y + (TAIL - 3) * unit
                    val bend = 14 * dp
                    cord.rewind()
                    cord.moveTo(from, y + 16 * dp)
                    cord.cubicTo(from, run - 2 * dp, from + 2 * dp, run, from + bend, run)
                    cord.lineTo(seat.x - bend, run)
                    cord.cubicTo(seat.x - 2 * dp, run, seat.x, run - 2 * dp, seat.x, minOf(tail, run))
                    drawCord(cord, WhiteCord, stroke, lift = 0f)
                    drawPlug(seat, WhiteCord, unit, 90f, seated = pulled < 0.2f)
                }
            }.padding(end = End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).fillMaxHeight()
                    .then(
                        if (kept == null) Modifier
                        else Modifier.selectable(open, remember { MutableInteractionSource() }, null, role = Role.Button, onClick = toggle)
                            .semantics { stateDescription = if (open) "Open" else "Closed" },
                    )
                    .padding(start = Side, top = 8.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(app.packageName, app.label, size = 36.dp)
                RowText(app.label, kept?.let(::keptLine), Modifier.weight(1f).padding(start = 14.dp, end = 8.dp))
            }
            val slot = with(LocalDensity.current) { Slot.toPx() }
            Row(
                Modifier.fillMaxHeight().selectableGroup().draggable(
                    rememberDraggableState { by -> scope.launch { at.snapTo((at.value + by / slot).coerceIn(0f, 2f)) } },
                    Orientation.Horizontal,
                    onDragStarted = {
                        held = true
                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        scope.launch { out.animateTo(1f, tween(90)) }
                    },
                    onDragStopped = {
                        val to = at.value.roundToInt()
                        choose(to)
                        scope.launch { out.animateTo(0f, tween(160)) }
                        at.animateTo(to.toFloat(), slide)
                        held = false
                    },
                ),
            ) {
                Ways.forEachIndexed { i, (_, name) ->
                    Box(
                        Modifier.width(Slot).fillMaxHeight()
                            .selectable(i == index, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { choose(i) }
                            .semantics { contentDescription = "${app.label}: $name" },
                    )
                }
            }
        }
        if (kept != null) AnimatedVisibility(open) {
            Column(Modifier.fillMaxWidth().background(board.low).padding(vertical = 4.dp)) {
                for (c in kept) LinkRow(c.name, "Still reaches you") { go(Routes.editor(c.id)) }
                LinkRow("Keep someone", "From the recent chats in ${app.label}") { go(Routes.editorFrom(app.packageName)) }
            }
        }
    }
}

private fun keptLine(kept: List<Contact>) = when (kept.size) {
    0 -> "Keep someone"
    1 -> "Keeps ${kept[0].name}"
    2 -> "Keeps ${kept[0].name}, ${kept[1].name}"
    else -> "Keeps ${kept[0].name} +${kept.size - 1}"
}
