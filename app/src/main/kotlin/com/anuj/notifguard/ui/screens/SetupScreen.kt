package com.anuj.notifguard.ui.screens

import android.app.Activity
import android.content.Intent
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Camera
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
import com.anuj.notifguard.ui.components.Strangers
import com.anuj.notifguard.ui.components.TAIL
import com.anuj.notifguard.ui.components.TAIL_WIDTH
import com.anuj.notifguard.ui.components.strangers
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.components.drawPlug
import com.anuj.notifguard.ui.coverStatusBar
import com.anuj.notifguard.ui.flood
import com.anuj.notifguard.ui.theme.GreenBoard
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.WhiteCord
import com.anuj.notifguard.ui.theme.YellowBoard
import com.anuj.notifguard.ui.theme.moving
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

    CompositionLocalProvider(LocalBoard provides board) {
        BoxWithConstraints(Modifier.fillMaxSize().flood(board)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .strangers(camera) { crowded.value }
                    .navigationBarsPadding()
                    .padding(horizontal = Side),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Spacer(Modifier.height(Strangers.Bottom + 48.dp))
                    Text(
                        if (on) "Only your people can reach you" else "Everyone can reach you",
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.displayMedium.copy(lineBreak = LineBreak.Heading),
                        color = board.ink,
                    )
                    Note("Pick two or three people or groups. Only they ping you, and everyone else goes quiet.", Modifier.padding(top = 12.dp))
                    GuardLever(on, { on = it }, Modifier.padding(top = 32.dp))
                }
                PlateButton("Set it up", Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 12.dp), onClick = start)
            }
        }
    }
}

/** What the most important step still open costs him, or null when none is. */
internal fun openStepLine(listening: Boolean, overlay: Boolean, battery: Boolean, sleepDone: Boolean): String? = when {
    !listening -> "The guard can't work until notification access is allowed."
    !overlay -> "Banners won't show until drawing over other apps is allowed."
    !battery -> "The phone may stop the guard until its battery use is unrestricted."
    !sleepDone -> "Samsung may stop the guard until NotifGuard is on its never sleeping list."
    else -> null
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
    val cord = remember { SetupCord() }
    val open = openStepLine(listening, status.overlay, status.unrestrictedBattery, sleepList == null || neverSleeps)

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .coverStatusBar { scroll.value.toFloat() }
                .fadeAtBottom()
                .verticalScroll(scroll)
                .setupCord(cord, LocalCamera.current, plugged = steps[next].done != true),
        ) {
            StepsTitle(ready, open, if (first) null else back)
            steps.forEachIndexed { i, step ->
                Step(
                    i + 1,
                    step,
                    next = i == next && step.done != true,
                    socket = if (i == next) Modifier.onGloballyPositioned(cord::socket) else Modifier,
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

/** Where the cord ends: the middle of one socket, measured from the top of the scrolled column. */
@Stable
private class SetupCord {
    private var column: LayoutCoordinates? = null
    private var spot: LayoutCoordinates? = null
    var end by mutableFloatStateOf(Float.NaN)
        private set

    fun column(c: LayoutCoordinates) {
        column = c
        find()
    }

    fun socket(c: LayoutCoordinates) {
        spot = c
        find()
    }

    private fun find() {
        val socket = spot?.takeIf { it.isAttached } ?: return
        end = (column?.takeIf { it.isAttached } ?: return).localPositionOf(socket, Offset(0f, socket.size.height / 2f)).y
    }
}

/**
 * One line from the camera, down the left through the sockets, to the socket [cord] ends at.
 * [plugged] puts a plug on that end, over the socket.
 */
private fun Modifier.setupCord(cord: SetupCord, camera: Camera, plugged: Boolean): Modifier =
    onGloballyPositioned(cord::column).drawWithCache {
        val dp = 1.dp.toPx()
        val x = CordX.toPx()
        val cx = camera.x.toPx()
        val road = camera.y.toPx() + 22 * dp
        val turn = road + 92 * dp
        val unit = CordWidth.toPx() / TAIL_WIDTH
        val stroke = CordStroke(CordWidth.toPx(), StrokeCap.Butt)
        val path = Path()
        onDrawWithContent {
            val end = cord.end
            if (end.isNaN()) {
                drawContent()
                return@onDrawWithContent
            }
            path.rewind()
            path.moveTo(cx, camera.y.toPx())
            path.cubicTo(cx - 6 * dp, road, x, road - 8 * dp, x, turn)
            // A plug takes the cord in a little way up its tail.
            path.lineTo(x, if (plugged) end - (TAIL - 3) * unit else end)
            drawCord(path, WhiteCord, stroke, lift = 0f)
            drawContent()
            if (plugged) drawPlug(Offset(x, end), WhiteCord, unit, degrees = -90f, seated = true)
        }
    }

/** The page goes away into the button under it, so nothing is sliced. */
@Composable
private fun Modifier.fadeAtBottom(): Modifier {
    val ground = LocalBoard.current.ground
    return drawWithCache {
        val top = size.height - 16.dp.toPx()
        val fade = Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground), top, size.height)
        onDrawWithContent {
            drawContent()
            drawRect(fade, Offset(0f, top), Size(size.width, size.height - top))
        }
    }
}

@Composable
private fun StepsTitle(ready: Boolean, open: String?, close: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp, end = 12.dp).height(56.dp)) {
            if (close != null) IconTap(Glyph.CLOSE, "Back", Modifier.align(Alignment.CenterEnd), onClick = close)
        }
        Text(
            if (ready) "Ready to guard" else "Set up the guard",
            Modifier.padding(start = Lanes.Single, end = Side).semantics { heading() },
            style = MaterialTheme.typography.displayMedium.copy(lineBreak = LineBreak.Heading),
            color = LocalBoard.current.ink,
        )
        if (open != null) Note(open, Modifier.padding(start = Lanes.Single, end = Side, top = 8.dp))
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun Step(number: Int, step: StepSpec, next: Boolean, socket: Modifier) {
    val done = step.done == true
    Row(
        Modifier
            .fillMaxWidth()
            // Room above the next step's socket for the plug going into it.
            .padding(top = if (next) 28.dp else 10.dp, bottom = 10.dp, end = Side)
            .animateContentSize(moving(spring(0.9f, 500f))),
    ) {
        Box(
            Modifier.padding(start = Side, end = Lanes.Single - Side - SocketSize).size(SocketSize).then(socket)
                .semantics { contentDescription = if (done) "${step.title}: done" else "Step $number" },
        ) {
            if (done) SocketCheck(true, size = SocketSize) else SocketMark(SocketSize)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Heading(step.title, Modifier.padding(top = 2.dp))
            // Finished steps fold away, so what's left stands out.
            if (!done) step.content(next)
        }
    }
}
