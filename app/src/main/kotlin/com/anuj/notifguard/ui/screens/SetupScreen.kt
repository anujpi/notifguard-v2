package com.anuj.notifguard.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.TURN_AGAIN
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.linkedByNumber
import com.anuj.notifguard.ui.LocalInstalledApps
import com.anuj.notifguard.ui.components.TextReach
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
import com.anuj.notifguard.ui.components.TAIL
import com.anuj.notifguard.ui.components.TAIL_WIDTH
import com.anuj.notifguard.ui.components.drawCord
import com.anuj.notifguard.ui.components.drawCordShadow
import com.anuj.notifguard.ui.components.drawPassing
import com.anuj.notifguard.ui.components.drawPlug
import com.anuj.notifguard.ui.components.drawSocket
import com.anuj.notifguard.ui.components.fadeIntoBoard
import com.anuj.notifguard.ui.coverStatusBar
import com.anuj.notifguard.ui.flood
import com.anuj.notifguard.ui.theme.Board
import com.anuj.notifguard.ui.theme.GreenBoard
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.Rubber
import com.anuj.notifguard.ui.theme.StrangerCord
import com.anuj.notifguard.ui.theme.WhiteCord
import com.anuj.notifguard.ui.theme.YellowBoard
import com.anuj.notifguard.ui.theme.cord
import com.anuj.notifguard.ui.theme.moving
import kotlinx.coroutines.launch

/** [first] = the very first run: greet, then walk through. */
@Composable
fun SetupScreen(graph: AppGraph, first: Boolean, bring: () -> Unit = {}, go: (String) -> Unit = {}, done: () -> Unit) {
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
        if (greeting) Welcome({ welcome = false }, bring) else Steps(graph, first, finish, done, go)
    }
}

/** Shows him what the switch does before asking for anything. */
@Composable
private fun Welcome(start: () -> Unit, bring: () -> Unit) {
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
            val page = constraints.maxHeight
            // The words take what they need at the bottom and the picture gets all the rest.
            Layout(
                {
                    Spacer(Modifier.threePicked(camera, board) { crowded.value })
                    Column(Modifier.navigationBarsPadding().padding(horizontal = Side)) {
                        Text(
                            if (on) "Only people you pick can reach you" else "Everyone can reach you",
                            Modifier.semantics { heading() },
                            style = MaterialTheme.typography.displayMedium.copy(lineBreak = LineBreak.Heading),
                            color = board.ink,
                        )
                        Note("Two or three people or groups. Everyone else goes quiet.", Modifier.padding(top = 8.dp))
                        GuardLever(on, { on = it }, Modifier.padding(top = 20.dp))
                        PlateButton("Set it up", Modifier.fillMaxWidth().padding(top = 24.dp), onClick = start)
                        PlateButton("Bring back from a file", Modifier.align(Alignment.CenterHorizontally).padding(vertical = 4.dp), ButtonTone.TEXT, onClick = bring)
                    }
                },
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            ) { (picture, words), limits ->
                val below = words.measure(limits.copy(minHeight = 0))
                val above = picture.measure(Constraints.fixed(limits.maxWidth, maxOf(page - below.height, 260.dp.roundToPx())))
                layout(limits.maxWidth, above.height + below.height) {
                    above.place(0, 0)
                    below.place(0, above.height)
                }
            }
        }
    }
}

/** Which cords stand for the people he will pick, and how far across their sockets are. */
private val picked = listOf(Aura.EMBER.cord, Aura.GOLD.cord, Aura.OCEAN.cord)
private const val CROWD = 10

/**
 * The whole idea in one picture: three cords from the camera to three sockets, and [out] 0..1 of everyone else
 * bursting out around them.
 */
private fun Modifier.threePicked(camera: Camera, board: Board, out: () -> Float): Modifier = drawWithCache {
    val dp = 1.dp.toPx()
    val cx = camera.x.toPx()
    val cy = camera.y.toPx()
    val unit = (size.height / 270f).coerceIn(dp, 1.5f * dp)
    val radius = 22 * unit
    val seat = size.height - radius - 20 * dp
    val end = seat - (TAIL - 3) * unit
    val fall = end - cy
    val left = Side.toPx() + radius
    val step = (size.width - 2 * left) / 2
    val own = CordStroke(TAIL_WIDTH * unit)
    val cords = List(3) { i ->
        val x = left + step * i
        Path().apply {
            moveTo(cx, cy)
            when (i) {
                0 -> cubicTo(cx - 10 * dp, cy + fall * 0.62f, x, cy + fall * 0.16f, x, end)
                1 -> cubicTo(cx + 96 * dp, cy + fall * 0.42f, x, cy + fall * 0.36f, x, end)
                else -> cubicTo(cx + 40 * dp, cy + fall * 0.3f, x, cy + fall * 0.02f, x, end)
            }
        }
    }
    val many = CordStroke(13 * dp)
    val whole = List(CROWD) { i ->
        // Left and right by turns, the highest first.
        val side = if (i % 2 == 0) -1 else 1
        val y = cy + (38 + (i + 0.5f) / CROWD * (seat - cy - 30 * dp) / dp) * dp
        val edge = if (side < 0) -16 * dp else size.width + 16 * dp
        PathMeasure().apply {
            setPath(
                Path().apply {
                    moveTo(cx, cy)
                    cubicTo(cx + side * 6 * dp, y + 6 * dp, edge - side * 120 * dp, y - 46 * dp, edge, y)
                },
                false,
            )
        }
    }
    val shown = List(CROWD) { Path() }
    val halo = if (board.isLight) Rubber else Color.Unspecified
    onDrawBehind {
        val grown = out()
        if (grown > 0.001f) {
            for (i in 0 until CROWD) {
                shown[i].rewind()
                whole[i].getSegment(0f, whole[i].length * (grown * 1.5f - 0.5f * i / CROWD).coerceIn(0f, 1f), shown[i], true)
                drawCordShadow(shown[i], many)
            }
            for (i in CROWD - 1 downTo 0) drawCord(shown[i], StrangerCord, many, lift = 0f)
        }
        for (i in 0..2) drawCordShadow(cords[i], own)
        for (i in 2 downTo 0) {
            val at = Offset(left + step * i, seat)
            drawSocket(at, radius, board.line)
            if (halo != Color.Unspecified) drawPlug(at, picked[i], unit, -90f, seated = true, halo = halo)
            drawCord(cords[i], picked[i], own, lift = 0f, halo = halo)
            drawPlug(at, picked[i], unit, -90f, seated = true)
        }
    }
}

/** What the most important step still open costs him, or null when none is. */
internal fun openStepLine(listening: Boolean, overlay: Boolean, battery: Boolean, sleepDone: Boolean, numbers: Boolean = true, shade: Boolean = true, picked: Boolean = true): String? = when {
    !listening -> "The guard can't work until notification access is allowed."
    !picked -> "Nobody can reach you until you pick someone."
    !overlay -> "Banners won't show until this app may show over others."
    !numbers -> "People linked by phone number can't be matched until Contacts is allowed."
    !battery -> "The phone may stop the guard until its battery use is unrestricted."
    !sleepDone -> "Samsung may stop the guard until NotifGuard is on its never sleeping list."
    !shade -> "Private messages leave nothing in the shade until notifications are allowed."
    else -> null
}

/** One thing to switch on. [optional] ones don't hold up the rest. [done] null = Android can't tell us, so it is never ticked off. */
private class StepSpec(val title: String, val done: Boolean?, val optional: Boolean = false, val content: @Composable (next: Boolean) -> Unit)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Steps(graph: AppGraph, first: Boolean, finish: () -> Unit, back: () -> Unit, go: (String) -> Unit) {
    val context = LocalContext.current
    val status = rememberAccess(graph)
    val scope = rememberCoroutineScope()
    var adding by rememberSaveable { mutableStateOf(false) }
    var originals by rememberSaveable { mutableStateOf(false) }
    var skipped by rememberSaveable { mutableStateOf(false) }
    val sleepList = remember { graph.access.neverSleepingIntent() }
    fun open(intent: Intent) {
        runCatching { context.startActivity(intent) }
    }
    val restricted = Build.VERSION.SDK_INT >= 33
    val listening = status.notificationAccess && status.listenerConnected
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val byNumber = contacts.any { it.linkedByNumber }
    val numbers = status.contacts || !byNumber
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val neverSleeps = settings.neverSleeps
    val picked = contacts.any { it.tier == Tier.PICKED }
    val installed = LocalInstalledApps.current
    val whatsApp = listOf(AppNames.WHATSAPP, AppNames.WHATSAPP_BUSINESS).firstOrNull { app -> installed.any { it.packageName == app } }
    val counts = (settings.privateInShade || settings.privateOnLock) && contacts.any { it.enabled && it.tier == Tier.PRIVATE }
    val ready = listening && status.overlay && status.unrestrictedBattery && numbers
    var refused by rememberSaveable { mutableStateOf(false) }
    var tried by rememberSaveable { mutableStateOf(false) }
    var quiet by rememberSaveable { mutableStateOf(false) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { quiet = !it }
    val askContacts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refused = !it }

    val steps = buildList {
        add(
            StepSpec("Notification access", listening) { next ->
                if (status.notificationAccess) {
                    Note(if (status.connecting) "Connecting…" else "Android cut it off. $TURN_AGAIN")
                } else {
                    Note("Lets NotifGuard see who is writing. None of it leaves your phone.")
                }
                val refusedOnce = restricted && tried && !status.notificationAccess
                if (refusedOnce) {
                    val ink = LocalBoard.current.ink
                    Note("Android refused? It does that once to apps installed from a file.", color = ink)
                    Note("1. Open App info", color = ink)
                    Note("2. Tap ⋮ at the top right, then Allow restricted settings", color = ink)
                    Note("3. Come back here and tap Allow access", color = ink)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (refusedOnce) {
                        PlateButton("Open App info", tone = if (next) ButtonTone.SOLID else ButtonTone.FLAT) { open(graph.access.appInfoIntent()) }
                    }
                    PlateButton("Allow access", tone = if (next && !refusedOnce) ButtonTone.SOLID else ButtonTone.FLAT) {
                        tried = true
                        // Some phones have no page for one app alone.
                        runCatching { context.startActivity(graph.access.notificationAccessIntent()) }
                            .onFailure { open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                    }
                }
            },
        )
        add(
            StepSpec("Show over other apps", status.overlay) { next ->
                Note("For the banner that names who wrote.")
                PlateButton("Allow", tone = if (next) ButtonTone.SOLID else ButtonTone.FLAT) { open(graph.access.overlayIntent()) }
            },
        )
        if (counts) add(
            StepSpec("Notifications", status.notifications, optional = true) { next ->
                Note("So the lock screen can say that a private message came, and the shade can keep a count. Never a name.")
                PlateButton("Allow notifications", tone = if (next) ButtonTone.SOLID else ButtonTone.FLAT) {
                    // Once refused, Android asks no more; its own page still works.
                    if (Build.VERSION.SDK_INT >= 33 && !quiet) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else open(graph.access.notificationSettingsIntent(context.packageName))
                }
            },
        )
        add(
            StepSpec("Contacts", status.contacts, optional = !byNumber) { next ->
                Note("Only for people you link by phone number. WhatsApp hides the number, so NotifGuard looks it up in your contacts. None of it leaves your phone.")
                if (refused) Note("If Android no longer asks, open App info, then Permissions, and allow Contacts.", color = LocalBoard.current.ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlateButton("Allow contacts", tone = if (next) ButtonTone.SOLID else ButtonTone.FLAT) {
                        askContacts.launch(Manifest.permission.READ_CONTACTS)
                    }
                    if (refused) PlateButton("Open App info", tone = ButtonTone.TEXT) { open(graph.access.appInfoIntent()) }
                }
            },
        )
        add(
            StepSpec("Unrestricted battery", status.unrestrictedBattery) { next ->
                Note("Stops the phone from putting the guard to sleep.")
                PlateButton("Set battery", tone = if (next) ButtonTone.SOLID else ButtonTone.FLAT) { open(graph.access.batteryIntent()) }
            },
        )
        if (sleepList != null) add(
            StepSpec("Never put it to sleep", neverSleeps) { next ->
                Note("In Samsung's list of Never sleeping apps, tap + and add NotifGuard.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlateButton("Open the list", tone = if (next && !ready) ButtonTone.SOLID else ButtonTone.FLAT) { open(sleepList) }
                    PlateButton("I've added it", tone = ButtonTone.TEXT) { scope.launch { graph.repository.updateSettings { it.copy(neverSleeps = true) } } }
                }
            },
        )
        add(
            StepSpec("Pick who can reach you", picked) { next ->
                Note("Once access is allowed, everyone you haven't picked goes quiet.")
                PlateButton("Add someone", tone = if (next) ButtonTone.SOLID else ButtonTone.FLAT) { adding = true }
            },
        )
    }
    val next = steps.indexOfFirst { it.done != true && !it.optional }
        .let { if (it < 0) steps.indexOfFirst { step -> step.done != true } else it }
        .let { if (it < 0) steps.lastIndex else it }
    val scroll = rememberScrollState()
    val cord = remember { SetupCord() }
    val open = openStepLine(listening, status.overlay, status.unrestrictedBattery, sleepList == null || neverSleeps, numbers, status.notifications || !counts, picked)

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .coverStatusBar { scroll.value.toFloat() }
                .fadeIntoBoard()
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
            Column(Modifier.padding(start = Lanes.Single, end = Side, top = 20.dp)) {
                if (whatsApp != null) PlateButton("Turn off Pop-up in WhatsApp", Modifier.offset(x = -TextReach), ButtonTone.TEXT) {
                    open(graph.access.notificationSettingsIntent(whatsApp))
                }
                Note("Chats muted inside WhatsApp itself send NotifGuard nothing.")
                if (!first) PlateButton("Hide the originals", Modifier.offset(x = -TextReach).padding(top = 8.dp), ButtonTone.TEXT) { originals = true }
            }
            if (!first) ProofRow { go(Routes.PROOF) }
            Spacer(Modifier.height(16.dp))
        }
        // With nobody picked everyone is silenced, so finishing like that has to be asked for first.
        val finished = ready && (picked || skipped)
        PlateButton(
            if (finished) "Done" else "Skip for now",
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Side, vertical = 12.dp),
            tone = if (finished) ButtonTone.SOLID else ButtonTone.TEXT,
            onClick = { if (ready && !finished) skipped = true else finish() },
        )
    }
    AddSheet(graph, adding, { adding = false }, go)
    OriginalsSheet(graph, originals) { originals = false }
}

private val CordWidth = 4.dp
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
        val unit = 0.5f * dp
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
            drawPassing(path, WhiteCord, stroke)
            drawContent()
            if (plugged) drawPlug(Offset(x, end), WhiteCord, unit, degrees = -90f, seated = true)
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
