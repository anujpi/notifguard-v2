package com.anuj.notifguard.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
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
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.ui.LocalInstalledApps
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.components.AppIcon
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.Field
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.GlyphIcon
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.LinkRow
import com.anuj.notifguard.ui.components.appColour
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
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.theme.CordColors
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.StrangerCord
import com.anuj.notifguard.ui.theme.WhiteCord
import com.anuj.notifguard.ui.theme.moving
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

/** Every app and where its cord goes. Who was picked comes through wherever that is; they are kept from here too. */
@Composable
fun AppsScreen(graph: AppGraph, back: () -> Unit, go: (String) -> Unit) {
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var all by rememberSaveable { mutableStateOf(false) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val apps = LocalInstalledApps.current
    // Sorted on entry and on a new search only, so a row doesn't jump away from the finger that moved it.
    val moved = remember(query) { settings.allowedPackages + settings.appModes.keys }
    fun update(change: (GuardSettings) -> GuardSettings) {
        scope.launch { graph.repository.updateSettings { change(it) } }
    }
    val found = apps.filter { it.label.contains(query.trim(), ignoreCase = true) }
    val (talk, others) = found.partition { it.packageName in Talk || it.packageName in AppNames.mail }
    val (first, rest) = others.partition { it.packageName in moved }
    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(back)
        val list = rememberLazyListState()
        LazyColumn(Modifier.weight(1f).navigationBarsPadding().dissolve(bottom = { list.canScrollForward }), list, contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                ScreenTitle("App by app")
                Note("Pull an app's plug to where it should go. People you picked can still reach you.", Modifier.padding(horizontal = Side, vertical = 8.dp))
                Field(query, { query = it }, "Search apps", Modifier.padding(horizontal = Side, vertical = 8.dp))
                if (apps.isNotEmpty() && found.isEmpty()) Note("No app by that name.", Modifier.padding(Side))
            }
            if (found.isNotEmpty()) stickyHeader { Places() }
            if (found.isNotEmpty() && query.isBlank()) item(key = "rest") {
                WireRow(
                    "Everyone else", if (settings.othersMode == OthersMode.TUCK_AWAY) AppWay.QUIET else AppWay.SHADE, StrangerCord, Rest,
                    "Apps left alone", { Strangers() },
                ) { way -> update { it.copy(othersMode = if (way == AppWay.QUIET) OthersMode.TUCK_AWAY else OthersMode.SILENCE) } }
            }
            fun rows(heading: String?, apps: List<InstalledApp>) {
                if (apps.isEmpty()) return
                if (heading != null) item(key = heading) { Heading(heading, Modifier.padding(start = Side, end = Side, top = 20.dp, bottom = 4.dp)) }
                items(apps, key = { it.packageName }) { app ->
                    val name = app.packageName
                    AppRow(
                        app, settings.way(name), settings.moved(name),
                        if (name in Talk) contacts.filter { it.reaches(name) } else null,
                        open == name, { open = if (open == name) null else name }, go,
                        { update { it.without(name) } },
                    ) { way -> update { it.with(name, way) } }
                }
            }
            rows("Chats, SMS and email", talk)
            rows("Moved by you", first)
            // They all go one way, so they are one bundle until he wants one of them.
            val (gone, along) = rest.partition { settings.moved(it.packageName) }
            if (along.isNotEmpty() && query.isBlank()) {
                item(key = "bundle") { Bundle(along, all) { all = !all } }
                // One moved just now stays in view when the rest are put away again.
                rows(null, if (all) rest else gone)
            } else rows("Every other app", rest)
        }
    }
}

/** Every app left alone, as the icons of a few. */
@Composable
private fun Bundle(apps: List<InstalledApp>, open: Boolean, toggle: () -> Unit) {
    val board = LocalBoard.current
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp).pressable(onClick = toggle).semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .heightIn(min = 68.dp).padding(horizontal = Side, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText("Every other app", if (apps.size == 1) "1 goes with everyone else" else "${apps.size} go with everyone else", Modifier.weight(1f).padding(end = 8.dp))
        val few = apps.take(4)
        Box(Modifier.width(32.dp + 20.dp * (few.size - 1))) {
            // The first lies on top; an edge of the board keeps them apart.
            for (i in few.indices.reversed()) Box(
                Modifier.padding(start = 20.dp * i).size(32.dp).background(board.ground, RoundedCornerShape(9.dp)).padding(2.dp),
            ) { AppIcon(few[i].packageName, few[i].label, size = 28.dp) }
        }
        GlyphIcon(Glyph.NEXT, Modifier.padding(start = 8.dp).rotate(if (open) -90f else 90f), board.sub, 20.dp)
    }
}

/** Where a person can be told apart from the rest. */
private val Talk = AppNames.chat + AppNames.phone + AppNames.sms

/** Never the private ones: this page isn't locked. */
private fun Contact.reaches(app: String) =
    enabled && tier == Tier.PICKED && handles.any { AppNames.handleApplies(it, app, tier) }

private val Ways = listOf(AppWay.SOUND to "Sound", AppWay.SHADE to "Shade", AppWay.QUIET to "Quiet box")

/** Everyone else at once can't make a sound: that is what the guard is for. */
private val Rest = listOf(AppWay.SHADE, AppWay.QUIET)
private val Slot = 48.dp
/** The last socket stands this far in, clear of where a back swipe starts. */
private val End = Side

/** What the three sockets below are, kept in sight. */
@Composable
private fun Places() {
    val board = LocalBoard.current
    // Each word has only its socket's width.
    val scale = LocalDensity.current.fontScale
    val style = MaterialTheme.typography.bodySmall
    val small = style.copy(fontSize = 14.sp * minOf(1f, 1.15f / scale), lineHeight = 16.sp * minOf(1f, 1.15f / scale), textAlign = TextAlign.Center)
    Row(Modifier.fillMaxWidth().background(board.ground).padding(start = Side, end = End, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
        Text("Where it goes", Modifier.weight(1f), style = style, color = board.sub, maxLines = 1)
        for ((_, name) in Ways) Text(name.replace(' ', '\n'), Modifier.width(Slot).clearAndSetSemantics {}, style = small, color = board.ink)
    }
}

/** An app, and who can reach him through it. Its cord has the app's colour once he gave it a place; until then it goes with the rest. */
@Composable
private fun AppRow(
    app: InstalledApp, way: AppWay, moved: Boolean, people: List<Contact>?, open: Boolean, toggle: () -> Unit, go: (String) -> Unit,
    follow: () -> Unit, move: (AppWay) -> Unit,
) {
    val name = app.packageName
    val colour = appColour(name)
    val cord = remember(moved, colour) { if (!moved) StrangerCord else colour?.let(::CordColors) ?: WhiteCord }
    val own = name in AppNames.sms || name in AppNames.mail
    Column {
        WireRow(
            app.label, way, cord, Ways.map { it.first },
            if (people != null) reachLine(people) else if (own && !moved) "Stays in the shade" else null,
            { AppIcon(name, app.label, size = 36.dp) },
            open, if (people != null || moved) toggle else null, move,
        )
        if (people != null || moved) AnimatedVisibility(open) {
            Column(Modifier.fillMaxWidth().background(LocalBoard.current.low).padding(vertical = 4.dp)) {
                for (c in people.orEmpty()) LinkRow(c.name, "Can reach you") { go(Routes.editor(c.id)) }
                if (people != null) LinkRow("Add someone", "From the recent chats in ${app.label}") { go(Routes.editorFrom(name)) }
                if (moved) LinkRow("Put it back", if (own) "It stays in the shade again" else "It goes with everyone else again", onClick = follow)
            }
        }
    }
}

/** The ones nobody picked, as in Settings. */
@Composable
private fun Strangers() {
    val board = LocalBoard.current
    Spacer(Modifier.size(36.dp).drawWithCache {
        val crowd = Crowd(10.3f / DiscRadius * density)
        onDrawBehind {
            crowd.behind(this, center, board.line, board.ground)
            crowd.front(this, center, board.line)
        }
    })
}

/** Something with a cord running from its picture to one of the sockets. */
@Composable
private fun WireRow(
    name: String, way: AppWay, colors: CordColors, ways: List<AppWay>, detail: String?, picture: @Composable () -> Unit,
    open: Boolean = false, toggle: (() -> Unit)? = null, move: (AppWay) -> Unit,
) {
    val board = LocalBoard.current
    val index = Ways.indexOfFirst { it.first == way }
    val first = Ways.size - ways.size
    val pull = rememberPull(index)
    val haptic = LocalHapticFeedback.current
    val slide = moving<Float>(tween(220, easing = FastOutSlowInEasing))
    val lift = moving<Float>(tween(120))
    LaunchedEffect(index, pull.held) { if (!pull.held) pull.at.animateTo(index.toFloat(), slide) }
    val now by rememberUpdatedState(index)
    val choose by rememberUpdatedState { to: Int ->
        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        if (to != now) move(Ways[to].first)
    }
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 76.dp).drawWithCache {
            val dp = 1.dp.toPx()
            val unit = 0.45f * dp
            // A cord of its own is thicker than one that only goes with the rest.
            val plain = colors === StrangerCord
            val stroke = CordStroke(TAIL_WIDTH * unit * if (plain) 0.7f else 1.1f)
            val halo = if (plain) board.line else Color.Unspecified
            val cord = Path()
            val y = (size.height - 16 * dp) / 2
            val slot = Slot.toPx()
            val left = size.width - End.toPx() - slot * 2.5f
            val run = size.height - 8 * dp
            val from = Side.toPx() + 18 * dp
            onDrawBehind {
                for (i in first..2) drawSocket(Offset(left + i * slot, y), 12 * dp, board.line)
                val at = pull.at.value
                val pulled = maxOf(pull.out.value, (abs(at - at.roundToInt()) * 4).coerceAtMost(1f))
                val seat = Offset(left + at * slot, y + pulled * 7 * dp)
                val tail = seat.y + (TAIL - 3) * unit
                val bend = 14 * dp
                cord.rewind()
                cord.moveTo(from, y + 16 * dp)
                cord.cubicTo(from, run - 2 * dp, from + 2 * dp, run, from + bend, run)
                cord.lineTo(seat.x - bend, run)
                cord.cubicTo(seat.x - 2 * dp, run, seat.x, run - 2 * dp, seat.x, minOf(tail, run))
                if (plain) drawPlug(seat, colors, unit, 90f, seated = pulled < 0.2f, halo = halo)
                drawCord(cord, colors, stroke, lift = 0f, halo = halo)
                drawPlug(seat, colors, unit, 90f, seated = pulled < 0.2f)
            }
        }.padding(end = End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).fillMaxHeight()
                .then(
                    if (toggle == null) Modifier
                    else Modifier.pressable(onClick = toggle).semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
                )
                .padding(start = Side, top = 8.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            picture()
            RowText(name, detail, Modifier.weight(1f).padding(start = 14.dp, end = 4.dp))
            if (toggle != null) GlyphIcon(Glyph.NEXT, Modifier.padding(end = 4.dp).rotate(if (open) -90f else 90f), board.sub, 18.dp)
        }
        Row(
            Modifier.fillMaxHeight()
                // In the last socket the way out is the way of the back swipe, from nearly as far out.
                .then(if (index == 2) Modifier.systemGestureExclusion() else Modifier)
                .selectableGroup()
                .pointerInput(pull) {
                    val slot = Slot.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                            change.consume()
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            pull.take(over / slot, first.toFloat(), lift)
                        } ?: return@awaitEachGesture
                        val dropped = horizontalDrag(start.id) {
                            pull.by(it.positionChange().x / slot, first.toFloat())
                            it.consume()
                        }
                        // Taken away by the system, it goes back where it was.
                        if (dropped) choose(pull.aim.roundToInt())
                        val to = if (dropped) pull.aim.roundToInt() else now
                        pull.letGo(to, slide, lift) { now == to }
                    }
                },
        ) {
            for (i in first..2) Box(
                Modifier.width(Slot).fillMaxHeight()
                    .selectable(i == index, remember { MutableInteractionSource() }, null, role = Role.RadioButton) { choose(i) }
                    .semantics { contentDescription = "$name: ${Ways[i].second}" },
            )
        }
    }
}

/** A row's plug: which socket it is at, in between while it moves, and how far [out] of it, 0 to 1. */
@Stable
private class Pull(index: Int, private val scope: CoroutineScope) {
    val at = Animatable(index.toFloat())
    val out = Animatable(0f)
    var held by mutableStateOf(false)
        private set
    var aim = index.toFloat()
        private set
    private var moves: Job? = null

    fun take(by: Float, least: Float, lift: AnimationSpec<Float>) {
        moves?.cancel()
        aim = at.value
        held = true
        scope.launch { out.animateTo(1f, lift) }
        by(by, least)
    }

    fun by(by: Float, least: Float) {
        aim = (aim + by).coerceIn(least, 2f)
        scope.launch { at.snapTo(aim) }
    }

    /** Held at [to] until the page knows it too, so that it never flicks back. */
    fun letGo(to: Int, slide: AnimationSpec<Float>, lift: AnimationSpec<Float>, done: () -> Boolean) {
        scope.launch { out.animateTo(0f, lift) }
        moves = scope.launch {
            at.animateTo(to.toFloat(), slide)
            withTimeoutOrNull(1_000) { snapshotFlow(done).first { it } }
            held = false
        }
    }
}

@Composable
private fun rememberPull(index: Int): Pull {
    val scope = rememberCoroutineScope()
    return remember { Pull(index, scope) }
}

private fun reachLine(people: List<Contact>) = if (people.isEmpty()) "Nobody picked" else "${people.size} can reach you"
