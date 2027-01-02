package com.anuj.notifguard.ui

import com.anuj.notifguard.data.keepTime
import com.anuj.notifguard.ui.components.SheetDrafts
import androidx.lifecycle.viewmodel.compose.viewModel
import com.anuj.notifguard.ui.components.LocalAnswer
import com.anuj.notifguard.ui.components.AnswerSheet
import com.anuj.notifguard.ui.components.Camera
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.WindowInsetsSides
import com.anuj.notifguard.ui.components.LocalAppIcons
import com.anuj.notifguard.ui.components.AppIcons
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.InstalledApp
import com.anuj.notifguard.ui.components.fadeIntoBoard
import com.anuj.notifguard.ui.components.BarFade
import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.data.Box as MessageBox
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.screens.LocalRemind
import com.anuj.notifguard.ui.screens.RemindHost
import kotlinx.coroutines.flow.first
import com.anuj.notifguard.ui.components.CameraSocket
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.components.RingFollows
import com.anuj.notifguard.ui.screens.AppsScreen
import com.anuj.notifguard.ui.screens.BackupScreen
import com.anuj.notifguard.ui.screens.BackupStep
import com.anuj.notifguard.ui.screens.DamagedScreen
import com.anuj.notifguard.ui.screens.DebugDetailScreen
import com.anuj.notifguard.ui.screens.DebugScreen
import com.anuj.notifguard.ui.screens.EditorScreen
import com.anuj.notifguard.ui.screens.FeedbackScreen
import com.anuj.notifguard.ui.screens.HomeScreen
import com.anuj.notifguard.ui.screens.InboxScreen
import com.anuj.notifguard.ui.screens.ProofScreen
import com.anuj.notifguard.ui.screens.ModesScreen
import com.anuj.notifguard.ui.screens.QuietScreen
import com.anuj.notifguard.ui.screens.RepliesScreen
import com.anuj.notifguard.ui.screens.SearchScreen
import com.anuj.notifguard.ui.screens.SettingsScreen
import com.anuj.notifguard.ui.screens.ThroughScreen
import com.anuj.notifguard.ui.screens.SetupScreen
import com.anuj.notifguard.ui.screens.VaultScreen
import com.anuj.notifguard.ui.screens.WordsScreen
import com.anuj.notifguard.ui.screens.rememberAccess
import com.anuj.notifguard.ui.theme.Board
import com.anuj.notifguard.ui.theme.GreenBoard
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.VaultBoard
import com.anuj.notifguard.ui.theme.YellowBoard
import com.anuj.notifguard.ui.theme.moving
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

/** A picked person's message that he asked, from its banner, to answer. */
class Asked(val contactId: Long, val key: String)

/** Implemented by the Application so the activity can reach the shared objects. */
interface GraphOwner {
    val graph: AppGraph
}

/** Draws the private contact's chosen animation inside the editor. */
typealias PrivatePreview = @Composable (PrivateStyle, Aura, String?, Modifier) -> Unit

object Routes {
    const val HOME = "home"
    const val INBOX = "inbox"
    const val QUIET = "quiet"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val SETUP = "setup"
    const val APPS = "apps"
    const val WORDS = "words"
    const val THROUGH = "through"
    const val MODES = "modes"
    const val REPLIES = "replies"
    const val VAULT = "vault"
    const val DEBUG = "debug"
    const val BACKUP = "backup"
    const val BRING = "bring"
    const val PROOF = "proof"
    const val FEEDBACK = "feedback"
    const val ENTRY = "debug/{id}"
    const val EDITOR = "editor/{id}"
    fun editor(id: Long) = "editor/$id"

    /** A new person, starting from the recent chats of one app. */
    fun editorFrom(app: String) = "editor/0@$app"

    /** A new person, with somebody who has written linked already. */
    fun editorWith(seen: Long) = "editor/0+$seen"
    fun entry(id: Long) = "debug/$id"
}

private val LocalAppLabels = compositionLocalOf { emptyMap<String, String>() }

/** Every app that can be opened, by name. Read once, off the main thread; empty until then. */
val LocalInstalledApps = compositionLocalOf { emptyList<InstalledApp>() }

/** The known apps keep our short names; anything else uses what the phone calls it. */
@Composable
fun appLabel(packageName: String): String =
    LocalAppLabels.current[packageName]?.takeIf { packageName !in AppNames.social } ?: AppNames.label(packageName)

@Composable
fun NotifGuardApp(
    graph: AppGraph,
    vault: VaultLock,
    vaultOf: MutableStateFlow<Long?> = remember { MutableStateFlow(null) },
    answerOf: MutableStateFlow<Asked?> = remember { MutableStateFlow(null) },
    privatePreview: PrivatePreview,
) {
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(graph) {
        graph.repository.awaitReady()
        ready = true
    }
    Box(Modifier.fillMaxSize().background(GreenBoard.ground)) {
        if (ready) {
            val apps by produceState(emptyList<InstalledApp>(), graph) {
                value = withContext(Dispatchers.IO) { graph.access.launchableApps() }
            }
            val labels = remember(apps) { apps.associate { it.packageName to it.label } }
            val icons = remember(graph) { AppIcons(graph.access::appIcon) }
            // Ahead of the pages that list them, so none shows a blank tile first. Waiting messages' apps come first.
            LaunchedEffect(icons, apps) {
                if (apps.isEmpty()) return@LaunchedEffect
                val waiting = graph.repository.apps(MessageBox.QUIET).first()
                withContext(Dispatchers.IO) { icons.warm(waiting + apps.map { it.packageName }) }
            }
            CompositionLocalProvider(LocalInstalledApps provides apps, LocalAppLabels provides labels, LocalAppIcons provides icons) { Screens(graph, vault, vaultOf, answerOf, privatePreview) }
        }
    }
}

@Composable
private fun Screens(graph: AppGraph, vault: VaultLock, vaultOf: MutableStateFlow<Long?>, answerOf: MutableStateFlow<Asked?>, preview: PrivatePreview) {
    val nav = rememberNavController()
    val start = rememberSaveable { if (graph.repository.settings.value.setupDone) Routes.HOME else Routes.SETUP }
    val route = nav.currentBackStackEntryAsState().value?.destination?.route

    val unlocked by vault.unlocked.collectAsStateWithLifecycle()
    LaunchedEffect(route) {
        if (route != null && route != Routes.VAULT && route != Routes.EDITOR) vault.lock()
    }
    val window = (LocalContext.current as? Activity)?.window
    // Not only once unlocked: a new or newly private person is typed into the editor with no lock yet.
    val secure = unlocked || route == Routes.VAULT || route == Routes.EDITOR || route == Routes.BACKUP || route == Routes.BRING
    LaunchedEffect(secure) {
        if (secure) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    val wanted by vaultOf.collectAsStateWithLifecycle()
    var opened by rememberSaveable { mutableStateOf<Long?>(null) }
    // Only for the visit it was asked for.
    LaunchedEffect(route) { if (route == Routes.HOME) opened = null }
    LaunchedEffect(wanted, route != null) {
        if (wanted == null || route == null) return@LaunchedEffect
        opened = wanted
        vaultOf.value = null
        if (graph.repository.settings.value.setupDone) nav.navigate(Routes.VAULT) { popUpTo(Routes.HOME) }
    }
    val reduced = LocalReducedMotion.current
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    // Only Home shows the board's state, so only Home is ever yellow.
    val access = rememberAccess(graph)
    val damaged by graph.repository.damaged.collectAsStateWithLifecycle()
    val home = if (settings.guardOn && access.guards && !damaged) GreenBoard else YellowBoard
    val board = when (route) {
        Routes.HOME -> home
        Routes.VAULT -> VaultBoard
        else -> GreenBoard
    }
    if (window != null) LaunchedEffect(board) {
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = board.isLight
            isAppearanceLightNavigationBars = board.isLight
        }
    }
    val sheet = viewModel<SheetDrafts>()
    // The reply sheet lies over whatever page is open, so nothing he was typing there is lost. Any app could ask for
    // this: it only ever shows a picked person's own message, with nothing filled in or sent.
    LaunchedEffect(answerOf) {
        answerOf.filterNotNull().collectLatest { asked ->
            answerOf.value = null
            fun picked() = graph.repository.settings.value.setupDone &&
                graph.repository.contacts.value.any { it.id == asked.contactId && it.tier == Tier.PICKED }
            if (!picked()) return@collectLatest
            // Storing is queued, so the message may be a moment behind the banner.
            val message = withTimeoutOrNull(ASKED_MILLIS) {
                graph.repository.messages(MessageBox.INBOX)
                    .mapNotNull { all -> all.firstOrNull { it.contactId == asked.contactId && it.notificationKey == asked.key && !it.mine } }
                    .first()
            }
            if (message != null && picked()) sheet.answering = message
        }
    }
    // Whether or not the guard itself is running to do it.
    LaunchedEffect(graph) { graph.repository.keepTime() }
    var reminding by remember { mutableStateOf<StoredMessage?>(null) }
    CompositionLocalProvider(LocalAnswer provides { sheet.answering = it }, LocalRemind provides { reminding = it }) { Box(Modifier.fillMaxSize()) {
        // A page is pulled in from the right, where the cords go, and let back out the same way.
        // Tabs lie side by side in the bar's order.
        NavHost(
            nav,
            startDestination = start,
            enterTransition = { if (reduced) EnterTransition.None else slideInHorizontally(travel) { it * toward(initialState.route, targetState.route) } },
            exitTransition = {
                if (reduced) ExitTransition.None
                else slideOutHorizontally(travel) { -it * toward(initialState.route, targetState.route) / if (areTabs(initialState.route, targetState.route)) 1 else 4 }
            },
            popEnterTransition = {
                if (reduced) EnterTransition.None
                else slideInHorizontally(travel) { -it * toward(targetState.route, initialState.route) / if (areTabs(initialState.route, targetState.route)) 1 else 4 }
            },
            popExitTransition = { if (reduced) ExitTransition.None else slideOutHorizontally(travel) { it * toward(targetState.route, initialState.route) } },
        ) {
            /** [ground] null: the page paints itself, and keeps clear of the sides itself. */
            fun NavGraphBuilder.screen(path: String, ground: Board? = GreenBoard, content: @Composable (String?) -> Unit) = composable(path) { entry ->
                val painted = if (ground == null) Modifier else Modifier.background(ground.ground).clearOfSides()
                Box(Modifier.fillMaxSize().then(painted).then(if (tabs.any { it.first == path }) Modifier.aboveTabBar() else Modifier)) {
                    CompositionLocalProvider(LocalCamera provides pageCamera(), LocalBoard provides (ground ?: GreenBoard)) { content(entry.arguments?.getString("id")) }
                }
            }
            val back: () -> Unit = { nav.popBackStack() }
            screen(Routes.SETUP) {
                SetupScreen(graph, first = nav.previousBackStackEntry == null, bring = { nav.navigate(Routes.BRING) }, go = nav::navigate) {
                    if (!nav.popBackStack()) nav.navigate(Routes.HOME) { popUpTo(Routes.SETUP) { inclusive = true } }
                }
            }
            composable(Routes.HOME) {
                CompositionLocalProvider(LocalBoard provides home) {
                    // The board floods from the camera over the whole screen; only what stands on it keeps off the sides.
                    Box(Modifier.fillMaxSize().flood(home).clearOfSides().aboveTabBar(fade = false)) {
                        CompositionLocalProvider(LocalCamera provides pageCamera()) {
                            if (damaged) DamagedScreen(graph) { nav.navigate(Routes.BRING) }
                            else HomeScreen(graph, nav::navigate) { nav.tab(it) }
                        }
                    }
                }
            }
            screen(Routes.INBOX) { InboxScreen(graph, nav::navigate) }
            screen(Routes.QUIET) { QuietScreen(graph, back, nav::navigate) }
            screen(Routes.SEARCH) { SearchScreen(graph, back) }
            screen(Routes.SETTINGS) { SettingsScreen(graph, nav::navigate) }
            screen(Routes.THROUGH) { ThroughScreen(graph, back, nav::navigate) }
            screen(Routes.MODES) { ModesScreen(graph, back) }
            screen(Routes.APPS) { AppsScreen(graph, back, nav::navigate) }
            screen(Routes.WORDS) { WordsScreen(graph, back) }
            screen(Routes.REPLIES) { RepliesScreen(graph, back) }
            screen(Routes.VAULT, VaultBoard) { VaultScreen(graph, vault, back, { opened = null; nav.navigate(it) }, opened) }
            screen(Routes.EDITOR, null) { id -> EditorScreen(graph, vault, id?.takeWhile(Char::isDigit)?.toLongOrNull() ?: 0, preview, back, id?.substringAfter('@', "")?.ifEmpty { null }, id?.substringAfter('+', "")?.toLongOrNull()) { nav.popBackStack(Routes.HOME, false) } }
            screen(Routes.BACKUP) { BackupScreen(graph, vault, back) }
            screen(Routes.PROOF) { ProofScreen(graph, back) }
            screen(Routes.FEEDBACK) { FeedbackScreen(graph, back) }
            screen(Routes.DEBUG) { DebugScreen(graph, back, nav::navigate) }
            screen(Routes.ENTRY) { id -> DebugDetailScreen(graph, id?.toLongOrNull() ?: 0, back) }
            screen(Routes.BRING) { BackupScreen(graph, vault, back, start = BackupStep.BRING) }
        }
    } }

    CompositionLocalProvider(LocalBoard provides board) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            AnimatedVisibility(
                route in tabs.map { it.first },
                enter = slideInVertically(moving(tween(220))) { it },
                exit = slideOutVertically(moving(tween(180))) { it },
            ) { TabBar(route) { nav.tab(it) } }
        }
        // Without a cord in it the ring is only a black button at the top of the page.
        val people by graph.repository.contacts.collectAsStateWithLifecycle()
        val corded = when (route) {
            Routes.HOME, Routes.SETUP, Routes.EDITOR, Routes.VAULT -> true
            Routes.INBOX -> people.any { it.tier == Tier.PICKED }
            else -> false
        }
        val ring = animateFloatAsState(if (corded) 1f else 0f, moving(tween(200)), label = "ring")
        CameraSocket { ring.value }
        Box(Modifier.fillMaxSize().clearOfSides()) {
            AnswerSheet(graph, sheet.answering, people.firstOrNull { it.id == sheet.answering?.contactId }?.name.orEmpty()) { sheet.answering = null }
            RemindHost(graph, reminding) { reminding = null }
        }
    }
}

private const val ASKED_MILLIS = 2_000L

private val travel = spring(0.95f, 480f, IntOffset(1, 1))

private val NavBackStackEntry.route get() = destination.route

private fun areTabs(a: String?, b: String?) = tabs.any { it.first == a } && tabs.any { it.first == b }

/** 1 when [to] lies to the right of [from], -1 to the left. Anything that isn't a tab is further right. */
private fun toward(from: String?, to: String?): Int {
    if (!areTabs(from, to)) return 1
    return if (tabs.indexOfFirst { it.first == to } > tabs.indexOfFirst { it.first == from }) 1 else -1
}

private val tabs = listOf(Routes.HOME to "Home", Routes.INBOX to "Inbox", Routes.SETTINGS to "Settings")

private fun NavHostController.tab(route: String) = navigate(route) {
    popUpTo(Routes.HOME) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/** Three words, and a bar over the one you are on. */
@Composable
private fun TabBar(current: String?, onSelect: (String) -> Unit) {
    val board = LocalBoard.current
    val index = tabs.indexOfFirst { it.first == current }.coerceAtLeast(0)
    val at by animateFloatAsState(index.toFloat(), moving(spring(0.8f, 600f)), label = "tab")
    Row(
        Modifier
            .fillMaxWidth()
            .background(board.low)
            .clearOfSides()
            .drawBehind {
                val w = 40.dp.toPx()
                drawRect(board.ink, Offset(size.width / tabs.size * (at + 0.5f) - w / 2, 0f), Size(w, 3.dp.toPx()))
            }
            .navigationBarsPadding(),
    ) {
        tabs.forEach { (route, label) ->
            val on = route == current
            Box(
                Modifier
                    .weight(1f)
                    .clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) { onSelect(route) }
                    .semantics {
                        selected = on
                        contentDescription = "$label tab"
                    }
                    .height(TabBarHeight),
                contentAlignment = Alignment.Center,
            ) { Text(label, style = MaterialTheme.typography.titleMedium, color = if (on) board.ink else board.sub, maxLines = 1) }
        }
    }
}

/** The system bars and the camera's cut-out at the left and right, which a phone on its side has. */
@Composable
fun sideInsets(): WindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)

@Composable
internal fun Modifier.clearOfSides(): Modifier = windowInsetsPadding(sideInsets())

/** The camera as a page kept clear of the sides sees it. With no hole at the top, cords come from the middle of the page. */
@Composable
private fun pageCamera(): Camera {
    val camera = LocalCamera.current
    val density = LocalDensity.current
    val sides = sideInsets()
    val left = sides.getLeft(density, LayoutDirection.Ltr)
    val right = sides.getRight(density, LayoutDirection.Ltr)
    val shift = with(density) { (if (camera.hole) left.toFloat() else (left + right) / 2f).toDp() }
    return if (shift == 0.dp) camera else Camera(camera.x - shift, camera.y, camera.hole)
}

/** Paints the board. A new colour spreads from the camera, the way the cords come. */
internal fun Modifier.flood(board: Board): Modifier = composed {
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

private val TabBarHeight = 60.dp

/** A tab's page stops at the bar: scrolled to the end, nothing of it is under the bar or behind a tab's touch area. */
@Composable
private fun Modifier.aboveTabBar(fade: Boolean = true): Modifier = navigationBarsPadding().padding(bottom = TabBarHeight).then(if (fade) Modifier.fadeIntoBoard() else Modifier)

/** Air under the last row of a tab's page. The bar and the navigation inset are already taken care of. */
val TabBarSpace = 24.dp

/**
 * Keeps the status bar readable once a page has scrolled under it. Put it outside the scroll.
 * @param scrolled pixels the page has moved up. The cover comes in over the first 40 dp, while the cords are still
 *   joined to the camera; anything huge once the top is gone.
 */
fun Modifier.coverStatusBar(scrolled: () -> Float): Modifier = composed {
    RingFollows(scrolled)
    val ground = LocalBoard.current.ground
    val bar = WindowInsets.statusBars
    drawWithCache {
        val height = bar.getTop(this).toFloat()
        val end = height + BarFade.toPx()
        val cover = Brush.verticalGradient(0f to ground, height / end to ground, 1f to ground.copy(alpha = 0f), startY = 0f, endY = end)
        onDrawWithContent {
            drawContent()
            val shown = (scrolled() / 40.dp.toPx()).coerceIn(0f, 1f)
            if (shown > 0f) drawRect(cover, size = Size(size.width, end), alpha = shown)
        }
    }
}
