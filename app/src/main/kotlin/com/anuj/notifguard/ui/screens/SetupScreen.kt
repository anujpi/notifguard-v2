package com.anuj.notifguard.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import android.content.Intent
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.ui.components.Appear
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.GlyphIcon
import com.anuj.notifguard.ui.components.GuardOrb
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PillButton
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.theme.GuardColors
import com.anuj.notifguard.ui.theme.colors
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
    AnimatedContent(
        welcome,
        transitionSpec = {
            (fadeIn(spring(stiffness = 300f)) + slideInHorizontally(spring(stiffness = 300f)) { it / 5 }) togetherWith fadeOut(spring(stiffness = 900f))
        },
        label = "setup",
    ) { greeting ->
        if (greeting) Welcome { welcome = false } else Steps(graph, first, finish, done)
    }
}

@Composable
private fun Welcome(start: () -> Unit) {
    var lit by remember { mutableStateOf(true) }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(32.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            GuardOrb(lit, listOf(Aura.EMBER, Aura.ROSE, Aura.ORCHID), { lit = it }, diameter = 216.dp)
        }
        Spacer(Modifier.height(24.dp))
        Appear(1) {
            Text(
                buildAnnotatedString {
                    append("Only ")
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = Aura.EMBER.colors.core)) { append("your people") }
                    append(" get to interrupt you.")
                },
                Modifier.padding(horizontal = 32.dp),
                style = MaterialTheme.typography.displayLarge,
                color = GuardColors.Text,
            )
        }
        Appear(4) {
            Note("Pick two or three. Everyone else waits quietly until you come looking.", Modifier.padding(start = 32.dp, end = 48.dp, top = 20.dp))
        }
        Spacer(Modifier.height(48.dp))
        Appear(7) { PillButton("Set it up", Modifier.fillMaxWidth().padding(horizontal = Side), onClick = start) }
        Spacer(Modifier.height(32.dp))
    }
}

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
    val needed = listOf(status.notificationAccess && status.listenerConnected, status.overlay, status.unrestrictedBattery)
    val ready = needed.all { it }

    Column(Modifier.fillMaxSize()) {
        TopBar(if (first) null else back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(
                if (ready) "Almost there." else "A few switches.",
                Modifier.padding(horizontal = Side),
                style = MaterialTheme.typography.displayMedium,
                color = GuardColors.Text,
            )
            Note(
                "Android keeps these on its own screens. Flip each one and come back; this page keeps up.",
                Modifier.padding(horizontal = Side, vertical = 10.dp),
            )
            var n = 0
            if (restricted) Step(++n, "Allow restricted settings", status.notificationAccess) {
                Note("Android blocks apps installed from a file. Try the next step once first. When it refuses, come back, open App info, tap ⋮ at the top right and choose Allow restricted settings.")
                if (!status.notificationAccess) PillButton("Open App info", tone = ButtonTone.LINE) { open(graph.access.appInfoIntent()) }
            }
            Step(++n, "Notification access", needed[0]) {
                Note(
                    if (status.notificationAccess && !status.listenerConnected) "Allowed, but Android isn't delivering yet. Switch it off and on again."
                    else "Lets NotifGuard see who is writing. Nothing leaves your phone.",
                )
                if (!needed[0]) PillButton("Allow access") { open(graph.access.notificationAccessIntent()) }
            }
            Step(++n, "Draw over other apps", status.overlay) {
                Note("For the banner that names who wrote.")
                if (!status.overlay) PillButton("Allow drawing", tone = ButtonTone.LINE) { open(graph.access.overlayIntent()) }
            }
            Step(++n, "Unrestricted battery", status.unrestrictedBattery) {
                Note("Stops the phone from putting the guard to sleep.")
                if (!status.unrestrictedBattery) PillButton("Set battery", tone = ButtonTone.LINE) { open(graph.access.batteryIntent()) }
            }
            if (sleepList != null) Step(++n, "Never put it to sleep", neverSleeps) {
                Note("In Samsung's list of Never sleeping apps, tap + and add NotifGuard.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Open the list", tone = ButtonTone.LINE) { open(sleepList) }
                    PillButton(if (neverSleeps) "Added" else "I've added it", tone = ButtonTone.LINE, glyph = if (neverSleeps) Glyph.CHECK else null) {
                        neverSleeps = !neverSleeps
                    }
                }
            }
            if (originals.isNotEmpty()) Step(++n, "Hide the originals", null, last = true) {
                Note("In each app below, open its message notifications and turn off Pop-up. Set Lock screen to hide content. Then a private message can't flash past before it is taken away.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    originals.forEach { app ->
                        PillButton(AppNames.label(app), tone = ButtonTone.LINE, glyph = if (app in visited) Glyph.CHECK else null) {
                            visited = (visited + app).distinct().toTypedArray()
                            open(graph.access.notificationSettingsIntent(app))
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        PillButton(
            if (ready) "Done" else "Skip for now",
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Side, vertical = 12.dp),
            tone = if (ready) ButtonTone.SOLID else ButtonTone.LINE,
            onClick = finish,
        )
    }
}

/** A step on the thread. Its light comes on once Android confirms it; [done] null = we can't tell. */
@Composable
private fun Step(number: Int, title: String, done: Boolean?, last: Boolean = false, content: @Composable () -> Unit) {
    Appear(number) {
        // A hairline thread joins one step's light to the next.
        val thread = Modifier.drawBehind {
            if (!last) {
                val x = (Side + 16.dp).toPx()
                drawLine(GuardColors.Text.copy(alpha = 0.14f), Offset(x, 50.dp.toPx()), Offset(x, size.height + 6.dp.toPx()), 1.dp.toPx())
            }
        }
        Row(Modifier.fillMaxWidth().then(thread).padding(horizontal = Side, vertical = 12.dp).animateContentSize()) {
            Box(
                Modifier.size(32.dp).clip(CircleShape)
                    .background(if (done == true) Aura.EMBER.colors.edge else GuardColors.Raised2)
                    .border(1.dp, GuardColors.Hairline, CircleShape)
                    .semantics { contentDescription = if (done == true) "$title: done" else "Step $number" },
                contentAlignment = Alignment.Center,
            ) {
                if (done == true) GlyphIcon(Glyph.CHECK, tint = GuardColors.Ink, size = 18.dp)
                else Text("$number", style = MaterialTheme.typography.labelMedium, color = GuardColors.Text)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Heading(title)
                // Finished steps fold away, so what's left stands out.
                if (done != true) content()
            }
        }
    }
}
