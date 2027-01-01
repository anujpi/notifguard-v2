package com.anuj.notifguard.ui.screens

import android.app.Activity
import android.content.Intent
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.CordStroke
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.GuardLever
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.IconTap
import com.anuj.notifguard.ui.components.Lanes
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.SocketCheck
import com.anuj.notifguard.ui.components.SocketMark
import com.anuj.notifguard.ui.components.cordFan
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.components.drawLane
import com.anuj.notifguard.ui.components.drawPlug
import com.anuj.notifguard.ui.coverStatusBar
import com.anuj.notifguard.ui.theme.Board
import com.anuj.notifguard.ui.theme.GreenBoard
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.WhiteCord
import com.anuj.notifguard.ui.theme.YellowBoard
import com.anuj.notifguard.ui.theme.cord
import com.anuj.notifguard.ui.theme.moving
import kotlin.math.hypot
import kotlinx.coroutines.launch

/** [first] = the very first run: greet, then walk through. */
@Composable
fun SetupScreen(graph: AppGraph, first: Boolean, done: () -> Unit) {
    var welcome by rememberSaveable { mutableStateOf(first && !graph.repository.settings.value.setupDone) }
    val scope = rememberCoroutineScope()
    val finish: () -> Unit = {
        scope.launch {
            graph.repository.updateSettings { it.copy(setupDone = true) }
            done()
        }
    }
    val slide = moving(spring<IntOffset>(0.95f, 480f))
    AnimatedContent(
        welcome,
        transitionSpec = { slideInHorizontally(slide) { it } togetherWith slideOutHorizontally(slide) { -it / 4 } },
        label = "setup",
    ) { greeting ->
        if (greeting) Welcome { welcome = false } else Steps(graph, first, finish, done)
    }
}

/** Shows him the switch before asking for anything: off, everybody's cords are in; on, three are left. */
@Composable
private fun Welcome(start: () -> Unit) {
    var on by rememberSaveable { mutableStateOf(false) }
    val board = if (on) GreenBoard else YellowBoard
    val camera = LocalCamera.current
    val density = LocalDensity.current

    // The app only turns the system icons dark for Home, and this page is yellow too.
    val window = (LocalContext.current as? Activity)?.window
    if (window != null) DisposableEffect(board) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.isAppearanceLightStatusBars = board.isLight
        bars.isAppearanceLightNavigationBars = board.isLight
        onDispose {
            bars.isAppearanceLightStatusBars = false
            bars.isAppearanceLightNavigationBars = false
        }
    }

    val crowded = animateFloatAsState(if (on) 0f else 1f, moving(tween(450)), label = "crowd")
    val cords = remember { listOf(Aura.EMBER.cord, Aura.GOLD.cord, Aura.OCEAN.cord) }
    var words by remember { mutableStateOf(0f) }

    CompositionLocalProvider(LocalBoard provides board) {
        BoxWithConstraints(Modifier.fillMaxSize().flood(board)) {
            val to = with(density) { words.toDp() }
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .cordFan(cords, camera, 74.dp, maxOf(to - 28.dp, 150.dp), { crowded.value }),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Spacer(Modifier.height(170.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { words = it.positionInParent().y }
                        .navigationBarsPadding()
                        .padding(horizontal = Side),
                ) {
                    Text(
                        if (on) "3 chats can reach you" else "Everyone can reach you",
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.displayLarge.copy(lineBreak = LineBreak.Heading),
                        color = board.ink,
                    )
                    Note("Pick two or three people or groups. Only they ping you, and everyone else goes quiet.", Modifier.padding(top = 12.dp))
                    GuardLever(on, { on = it }, Modifier.padding(top = 32.dp))
                    PlateButton("Set it up", Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 20.dp), onClick = start)
                }
            }
        }
    }
}

/** A new board colour spreads from the camera, as it does on Home. */
private fun Modifier.flood(board: Board): Modifier = composed {
    val camera = LocalCamera.current
    val reduced = LocalReducedMotion.current
    var under by remember { mutableStateOf(board) }
    val reach = remember { Animatable(1f) }
    LaunchedEffect(board) {
        if (under === board) return@LaunchedEffect
        if (!reduced) {
            reach.snapTo(0f)
            reach.animateTo(1f, tween(420))
        }
        under = board
    }
    drawBehind {
        drawRect(under.ground)
        // Until the effect has run there is a frame where the new colour has reached nowhere yet.
        val r = if (under === board || (reach.value == 1f && !reduced)) 0f else reach.value
        if (r > 0f) drawCircle(board.ground, hypot(size.width, size.height) * r, Offset(camera.x.toPx(), camera.y.toPx()))
    }
}

/** One thing to switch on. [done] null = Android can't tell us, so it is never ticked off. */
private class StepSpec(val title: String, val done: Boolean?, val content: @Composable (next: Boolean) -> Unit)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Steps(graph: AppGraph, first: Boolean, finish: () -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val status = rememberAccess(graph)
    var visited by rememberSaveable { mutableStateOf(emptyList<String>().toTypedArray()) }
    var neverSleeps by rememberSaveable { mutableStateOf(false) }
    val sleepList = remember { graph.access.neverSleepingIntent() }
    fun open(intent: Intent) {
        runCatching { context.startActivity(intent) }
    }
    val originals = remember {
        val installed = graph.access.launchableApps().map { it.packageName }.toSet()
        listOfNotNull(
            AppNames.WHATSAPP.takeIf { it in installed },
            AppNames.WHATSAPP_BUSINESS.takeIf { it in installed },
            AppNames.INSTAGRAM.takeIf { it in installed },
            listOf(AppNames.SAMSUNG_DIALER, AppNames.GOOGLE_DIALER).firstOrNull { it in installed },
        )
    }
    val restricted = Build.VERSION.SDK_INT >= 33
    val listening = status.notificationAccess && status.listenerConnected
    val ready = listening && status.overlay && status.unrestrictedBattery

    val steps = buildList {
        add(
            StepSpec("Notification access", listening) { next ->
                if (status.notificationAccess) {
                    Note("Allowed, but Android isn't delivering yet. Switch it off and on again.")
                } else {
                    Note("Lets NotifGuard see who is writing. Nothing leaves your phone.")
                    if (restricted) {
                        Note("Try Allow access first. Android will refuse, because this app was installed from a file.", color = LocalBoard.current.ink)
                        Note("Then open App info, tap ⋮ at the top right, choose Allow restricted settings, and try again.", color = LocalBoard.current.ink)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlateButton("Allow access", tone = if (next) ButtonTone.SOLID else ButtonTone.LINE) { open(graph.access.notificationAccessIntent()) }
                    if (restricted && !status.notificationAccess) {
                        PlateButton("Open App info", tone = ButtonTone.LINE) { open(graph.access.appInfoIntent()) }
                    }
                }
            },
        )
        add(
            StepSpec("Draw over other apps", status.overlay) { next ->
                Note("For the banner that names who wrote.")
                PlateButton("Allow drawing", tone = if (next) ButtonTone.SOLID else ButtonTone.LINE) { open(graph.access.overlayIntent()) }
            },
        )
        add(
            StepSpec("Unrestricted battery", status.unrestrictedBattery) { next ->
                Note("Stops the phone from putting the guard to sleep.")
                PlateButton("Set battery", tone = if (next) ButtonTone.SOLID else ButtonTone.LINE) { open(graph.access.batteryIntent()) }
            },
        )
        if (sleepList != null) add(
            StepSpec("Never put it to sleep", neverSleeps) { next ->
                Note("In Samsung's list of Never sleeping apps, tap + and add NotifGuard.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlateButton("Open the list", tone = if (next && !ready) ButtonTone.SOLID else ButtonTone.LINE) { open(sleepList) }
                    PlateButton("I've added it", tone = ButtonTone.LINE) { neverSleeps = true }
                }
            },
        )
        if (originals.isNotEmpty()) add(
            StepSpec("Hide the originals", null) {
                Note("In each app below, open its message notifications and turn off Pop-up. Set Lock screen to hide content. Then a private message can't flash past before it is taken away.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    originals.forEach { app ->
                        PlateButton(AppNames.label(app), tone = ButtonTone.LINE, glyph = if (app in visited) Glyph.CHECK else null) {
                            visited = (visited + app).distinct().toTypedArray()
                            open(graph.access.notificationSettingsIntent(app))
                        }
                    }
                }
            },
        )
    }
    val next = steps.indexOfFirst { it.done != true }.let { if (it < 0) steps.lastIndex else it }
    val scroll = rememberScrollState()

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).coverStatusBar { scroll.value > 0 }.verticalScroll(scroll)) {
            StepsTitle(ready, if (first) null else back)
            steps.forEachIndexed { i, step ->
                Step(
                    i + 1,
                    step,
                    cord = when {
                        i < next -> CordRun.THROUGH
                        i == next && step.done != true -> CordRun.PLUGGED
                        i == next -> CordRun.THROUGH
                        else -> CordRun.NONE
                    },
                )
            }
            Spacer(Modifier.height(16.dp))
        }
        PlateButton(
            if (ready) "Done" else "Skip for now",
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Side, vertical = 12.dp),
            tone = if (ready) ButtonTone.SOLID else ButtonTone.LINE,
            onClick = finish,
        )
    }
}

private val CordWidth = 9.dp
private val SocketSize = 32.dp
/** Middle of the cord and of every socket on it. */
private val CordX = Side + 16.dp

/** The title, with the cord coming from the camera and bending down the left past it. */
@Composable
private fun StepsTitle(ready: Boolean, close: (() -> Unit)?) {
    val camera = LocalCamera.current
    Column(
        Modifier.fillMaxWidth().drawWithCache {
            val w = CordWidth.toPx()
            val x = CordX.toPx()
            val cx = camera.x.toPx()
            val cy = camera.y.toPx()
            val road = cy + 22.dp.toPx()
            val turn = road + 92.dp.toPx()
            val bend = Path().apply {
                moveTo(cx, cy)
                cubicTo(cx - 6.dp.toPx(), road, x, road - 8.dp.toPx(), x, turn)
            }
            val stroke = CordStroke(w, StrokeCap.Butt)
            onDrawBehind {
                drawCord(bend, WhiteCord, stroke, lift = 0f)
                drawLane(x, turn - 3.dp.toPx(), size.height + 1, w, WhiteCord)
            }
        },
    ) {
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp, end = 12.dp).height(56.dp)) {
            if (close != null) IconTap(Glyph.CLOSE, "Back", Modifier.align(Alignment.CenterEnd), onClick = close)
        }
        Text(
            if (ready) "Ready to guard" else "Set up the guard",
            Modifier.padding(start = Lanes.Single, end = Side).semantics { heading() },
            style = MaterialTheme.typography.displayMedium.copy(lineBreak = LineBreak.Heading),
            color = LocalBoard.current.ink,
        )
        Note(
            if (ready) "It has what it needs. Any step still open is worth doing." else "Android keeps these on its own screens. Turn each one on, then come back.",
            Modifier.padding(start = Lanes.Single, end = Side, top = 8.dp, bottom = 16.dp),
        )
    }
}

private enum class CordRun { THROUGH, PLUGGED, NONE }

@Composable
private fun Step(number: Int, step: StepSpec, cord: CordRun) {
    val done = step.done == true
    // Room above the next step's socket for the plug going into it.
    val top = if (cord == CordRun.PLUGGED) 28.dp else 10.dp
    Row(
        Modifier
            .fillMaxWidth()
            .drawWithCache {
                val x = CordX.toPx()
                val y = (top + SocketSize / 2).toPx()
                val w = CordWidth.toPx()
                val unit = CordWidth.toPx() / 12f
                onDrawWithContent {
                    // Behind a finished step's plug, but the open step's plug goes on top of its socket.
                    if (cord == CordRun.THROUGH) drawLane(x, 0f, size.height + 1, w, WhiteCord)
                    drawContent()
                    if (cord == CordRun.PLUGGED) {
                        val tail = y - 40 * unit
                        if (tail > 0f) drawLane(x, 0f, tail, w, WhiteCord)
                        drawPlug(Offset(x, y), WhiteCord, unit, degrees = -90f, seated = true)
                    }
                }
            }
            .padding(top = top, bottom = 10.dp, end = Side)
            .animateContentSize(moving(spring(0.9f, 500f))),
    ) {
        Box(
            Modifier.padding(start = Side, end = Lanes.Single - Side - SocketSize).size(SocketSize)
                .semantics { contentDescription = if (done) "${step.title}: done" else "Step $number" },
        ) {
            if (done) SocketCheck(true, size = SocketSize) else SocketMark(SocketSize)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Heading(step.title, Modifier.padding(top = 2.dp))
            // Finished steps fold away, so what's left stands out.
            if (!done) step.content(cord == CordRun.PLUGGED)
        }
    }
}
