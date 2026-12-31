package com.anuj.notifguard.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.Brush
import com.anuj.notifguard.core.AppNames
import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.PrivateStyle
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.GlyphIcon
import com.anuj.notifguard.ui.components.Orb
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.screens.AppsScreen
import com.anuj.notifguard.ui.screens.DebugDetailScreen
import com.anuj.notifguard.ui.screens.DebugScreen
import com.anuj.notifguard.ui.screens.EditorScreen
import com.anuj.notifguard.ui.screens.HomeScreen
import com.anuj.notifguard.ui.screens.InboxScreen
import com.anuj.notifguard.ui.screens.QuietScreen
import com.anuj.notifguard.ui.screens.SettingsScreen
import com.anuj.notifguard.ui.screens.SetupScreen
import com.anuj.notifguard.ui.screens.VaultScreen
import com.anuj.notifguard.ui.theme.GuardColors
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Implemented by the Application so the activity can reach the shared objects. */
interface GraphOwner {
    val graph: AppGraph
}

/** Draws the private contact's chosen animation inside the editor. */
typealias PrivatePreview = @Composable (PrivateStyle, Aura, String?, Modifier) -> Unit

val OrbPreview: PrivatePreview = { _, aura, symbol, modifier ->
    Box(modifier, contentAlignment = Alignment.Center) { Orb(aura, 96.dp, symbol = symbol, energy = 0.9f) }
}

object Routes {
    const val HOME = "home"
    const val INBOX = "inbox"
    const val QUIET = "quiet"
    const val SETTINGS = "settings"
    const val SETUP = "setup"
    const val APPS = "apps"
    const val VAULT = "vault"
    const val DEBUG = "debug"
    const val ENTRY = "debug/{id}"
    const val EDITOR = "editor/{id}"
    fun editor(id: Long) = "editor/$id"
    fun entry(id: Long) = "debug/$id"
}

@OptIn(ExperimentalSharedTransitionApi::class)
private val LocalShared = compositionLocalOf<Pair<SharedTransitionScope, AnimatedVisibilityScope>?> { null }

/** The same person's light on two screens: it travels from one to the other. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedOrb(id: Long): Modifier {
    val (shared, visibility) = LocalShared.current ?: return this
    if (LocalReducedMotion.current || id == 0L) return this
    return with(shared) { sharedBounds(rememberSharedContentState("orb-$id"), visibility) }
}

private val LocalAppLabels = compositionLocalOf { emptyMap<String, String>() }

/** The known apps keep our short names; anything else uses what the phone calls it. */
@Composable
fun appLabel(packageName: String): String =
    LocalAppLabels.current[packageName]?.takeIf { packageName !in AppNames.social } ?: AppNames.label(packageName)

@Composable
fun NotifGuardApp(graph: AppGraph, vault: VaultLock, privatePreview: PrivatePreview = OrbPreview) {
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(graph) {
        graph.repository.awaitReady()
        ready = true
    }
    Box(Modifier.fillMaxSize().background(GuardColors.Ink)) {
        if (ready) {
            val labels by produceState(emptyMap<String, String>(), graph) {
                value = withContext(Dispatchers.IO) { graph.access.launchableApps().associate { it.packageName to it.label } }
            }
            CompositionLocalProvider(LocalAppLabels provides labels) { Screens(graph, vault, privatePreview) }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Screens(graph: AppGraph, vault: VaultLock, preview: PrivatePreview) {
    val nav = rememberNavController()
    val start = rememberSaveable { if (graph.repository.settings.value.setupDone) Routes.HOME else Routes.SETUP }
    val route = nav.currentBackStackEntryAsState().value?.destination?.route

    val unlocked by vault.unlocked.collectAsStateWithLifecycle()
    LaunchedEffect(route) {
        if (route != null && route != Routes.VAULT && route != Routes.EDITOR) vault.lock()
    }
    val window = (LocalContext.current as? Activity)?.window
    // Not only once unlocked: a new or newly private person is typed into the editor with no lock yet.
    val secure = unlocked || route == Routes.VAULT || route == Routes.EDITOR
    LaunchedEffect(secure) {
        if (secure) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    SharedTransitionLayout(Modifier.fillMaxSize()) {
        NavHost(
            nav,
            startDestination = start,
            enterTransition = { fadeIn(spring(stiffness = 500f)) + scaleIn(spring(dampingRatio = 0.85f, stiffness = 420f), initialScale = 0.95f) },
            exitTransition = { fadeOut(spring(stiffness = 1500f)) },
            popEnterTransition = { fadeIn(spring(stiffness = 500f)) + scaleIn(spring(stiffness = 420f), initialScale = 1.03f) },
            popExitTransition = { fadeOut(spring(stiffness = 900f)) + scaleOut(spring(stiffness = 420f), targetScale = 0.92f) },
        ) {
            fun NavGraphBuilder.screen(path: String, content: @Composable (String?) -> Unit) = composable(path) { entry ->
                CompositionLocalProvider(LocalShared provides (this@SharedTransitionLayout to this)) {
                    content(entry.arguments?.getString("id"))
                }
            }
            val back: () -> Unit = { nav.popBackStack() }
            screen(Routes.SETUP) {
                SetupScreen(graph, first = nav.previousBackStackEntry == null) {
                    if (!nav.popBackStack()) nav.navigate(Routes.HOME) { popUpTo(Routes.SETUP) { inclusive = true } }
                }
            }
            screen(Routes.HOME) { HomeScreen(graph, nav::navigate) { nav.tab(it) } }
            screen(Routes.INBOX) { InboxScreen(graph, nav::navigate) }
            screen(Routes.QUIET) { QuietScreen(graph, back) }
            screen(Routes.SETTINGS) { SettingsScreen(graph, nav::navigate) }
            screen(Routes.APPS) { AppsScreen(graph, back) }
            screen(Routes.VAULT) { VaultScreen(graph, vault, back, nav::navigate) }
            screen(Routes.EDITOR) { id -> EditorScreen(graph, vault, id?.toLongOrNull() ?: 0, preview, back) { nav.popBackStack(Routes.HOME, false) } }
            screen(Routes.DEBUG) { DebugScreen(graph, back, nav::navigate) }
            screen(Routes.ENTRY) { id -> DebugDetailScreen(graph, id?.toLongOrNull() ?: 0, back) }
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        // Content dissolves before it reaches the bar.
        if (route in tabs.map { it.first }) {
            Box(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(0f to GuardColors.Ink.copy(alpha = 0f), 0.38f to GuardColors.Ink.copy(alpha = 0.97f), 1f to GuardColors.Ink))
                    .navigationBarsPadding().height(108.dp),
            )
        }
        AnimatedVisibility(
            route in tabs.map { it.first },
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
        ) { TabBar(route) { nav.tab(it) } }
    }
}

private val tabs = listOf(
    Triple(Routes.HOME, "Home", Glyph.HOME),
    Triple(Routes.INBOX, "Inbox", Glyph.INBOX),
    Triple(Routes.SETTINGS, "Settings", Glyph.SETTINGS),
)

private fun NavHostController.tab(route: String) = navigate(route) {
    popUpTo(Routes.HOME) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun TabBar(current: String?, onSelect: (String) -> Unit) {
    Row(
        Modifier
            .navigationBarsPadding()
            .padding(bottom = 14.dp)
            .clip(CircleShape)
            .background(GuardColors.Raised2)
            .border(1.dp, GuardColors.Hairline, CircleShape)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEach { (route, label, glyph) ->
            val on = route == current
            Row(
                Modifier
                    .pressable(role = Role.Tab) { onSelect(route) }
                    .semantics {
                        selected = on
                        contentDescription = "$label tab"
                    }
                    .clip(CircleShape)
                    .background(if (on) GuardColors.Text else GuardColors.Raised2.copy(alpha = 0f))
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlyphIcon(glyph, tint = if (on) GuardColors.Ink else GuardColors.Muted, size = 20.dp)
                if (on) {
                    Spacer(Modifier.width(8.dp))
                    Text(label, style = MaterialTheme.typography.labelLarge, color = GuardColors.Ink)
                }
            }
        }
    }
}

/** Room to leave under scrolling tab screens so the floating bar covers nothing. */
val TabBarSpace = 112.dp
