package com.anuj.notifguard.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box as MessageBox
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.VaultLock
import com.anuj.notifguard.ui.appLabel
import com.anuj.notifguard.ui.clock
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Empty
import com.anuj.notifguard.ui.components.Face
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.IconTap
import com.anuj.notifguard.ui.components.LaneRow
import com.anuj.notifguard.ui.components.Lanes
import com.anuj.notifguard.ui.components.LocalCamera
import com.anuj.notifguard.ui.components.NameText
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.Time
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.drawShutter
import com.anuj.notifguard.ui.components.lanePage
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.components.singleLane
import com.anuj.notifguard.ui.dayLabel
import com.anuj.notifguard.ui.dayOf
import com.anuj.notifguard.ui.theme.LocalBoard
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.cord

/** Shows [content] only after the phone's owner proves it is them. */
@Composable
fun Gate(vault: VaultLock, onBack: () -> Unit, content: @Composable () -> Unit) {
    // Not lifecycle-aware: a lock taken on the way out must be known before the first frame back.
    val unlocked by vault.unlocked.collectAsState()
    // Ask by itself once, on the way in. Leaving locks again, and that must not bring the prompt back.
    var asked by rememberSaveable { mutableStateOf(vault.unlocked.value) }
    val reduced = LocalReducedMotion.current
    // Unlocking lifts the shutter, then shows what is behind it. Locking cuts, so nothing private lingers on screen.
    val transition: AnimatedContentTransitionScope<Boolean>.() -> ContentTransform = {
        if (targetState && !reduced) fadeIn(tween(200, delayMillis = 220)) togetherWith fadeOut(tween(100, delayMillis = 220))
        else EnterTransition.None togetherWith ExitTransition.None
    }
    AnimatedContent(unlocked, transitionSpec = transition, label = "gate") { open ->
        if (open) content()
        else {
            val lift = this.transition.animateFloat({ tween(if (reduced) 0 else 240) }, label = "shutter") { if (it == EnterExitState.PostExit) 1f else 0f }
            LockedDoor(vault, onBack, lift, askNow = !asked) { asked = true }
        }
    }
}

@Composable
private fun LockedDoor(
    vault: VaultLock,
    onBack: () -> Unit,
    lift: State<Float>,
    askNow: Boolean,
    onAsked: () -> Unit,
) {
    val context = LocalContext.current
    val board = LocalBoard.current
    val possible = remember { vault.available() }
    var error by remember { mutableStateOf<String?>(null) }
    val unlock = {
        error = null
        vault.unlock { error = it }
    }
    LaunchedEffect(Unit) {
        if (possible && askNow) {
            onAsked()
            unlock()
        }
    }
    // Centred under the camera: the one page that is a door and not a list.
    Column(Modifier.fillMaxSize().background(board.ground), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(onBack)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Side, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(
                Modifier.padding(top = 96.dp).size(148.dp).clip(CircleShape)
                    .pressable(label = "Unlock", enabled = possible) { unlock() }
                    .drawBehind { drawShutter(center, size.minDimension / 2, board.line, lift.value) },
            )
            Text(
                "Private",
                Modifier.padding(top = 32.dp).semantics { heading() },
                style = MaterialTheme.typography.displayLarge,
                color = board.ink,
            )
            Note(
                if (possible) error ?: "Your fingerprint or PIN opens this."
                else "Your phone has no screen lock. Set a PIN or fingerprint, then come back.",
                Modifier.padding(top = 8.dp).widthIn(max = 300.dp),
                align = TextAlign.Center,
            )
        }
        PlateButton(
            if (possible) "Unlock" else "Open security settings",
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Side).padding(bottom = 24.dp),
        ) {
            if (possible) unlock() else runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
        }
    }
}

@Composable
fun VaultScreen(graph: AppGraph, vault: VaultLock, back: () -> Unit, go: (String) -> Unit) {
    Gate(vault, back) { Timeline(graph, back, go) }
}

@Composable
private fun Timeline(graph: AppGraph, back: () -> Unit, go: (String) -> Unit) {
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val contact = contacts.firstOrNull { it.tier == Tier.PRIVATE }
    val messages by remember(graph) { graph.repository.messages(MessageBox.VAULT) }.collectAsStateWithLifecycle(null)
    LaunchedEffect(messages?.size) { if (messages?.any { !it.read } == true) graph.repository.markRead(MessageBox.VAULT) }
    val board = LocalBoard.current

    if (contact == null) {
        Column(Modifier.fillMaxSize().background(board.ground)) {
            TopBar(back)
            Empty("No private contact", "Add someone and choose Private to keep them in here.")
        }
        return
    }
    val lanes = remember(contact.aura) { singleLane(contact.aura.cord) }
    Column(Modifier.fillMaxSize().background(board.ground).lanePage(lanes, LocalCamera.current, board.ground)) {
        // Back sits at the text edge, clear of the bend.
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = Lanes.Single - 12.dp, end = Side, top = 16.dp).heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTap(Glyph.BACK, "Back", onClick = back)
            Spacer(Modifier.weight(1f))
            PlateButton("Edit", tone = ButtonTone.LINE) { go(Routes.editor(contact.id)) }
        }
        Who(lanes, contact)
        val list = messages ?: return@Column
        if (list.isEmpty()) {
            Box(Modifier.padding(start = Lanes.Single - Side)) {
                Empty("Nothing yet", "When they write, it is taken out of your notifications and kept here.")
            }
            return@Column
        }
        // Newest first from the store; reverseLayout puts the newest at the bottom.
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 20.dp),
            reverseLayout = true,
        ) {
            items(list.size, key = { list[it].id }) { i ->
                val m = list[i]
                val older = list.getOrNull(i + 1)
                Column {
                    if (older == null || dayOf(older.time) != dayOf(m.time)) {
                        LaneRow(lanes, gutter = Lanes.Single) {
                            Heading(dayLabel(dayOf(m.time)), Modifier.padding(top = 20.dp, bottom = 4.dp, end = Side))
                        }
                    }
                    Message(lanes, m) { graph.chats.open(m.notificationKey, m.packageName) }
                }
            }
        }
    }
}

/** Their name, with the cord plugged into it. */
@Composable
private fun Who(lanes: Lanes, contact: Contact) {
    val style = MaterialTheme.typography.displayLarge
    val line = with(LocalDensity.current) { style.lineHeight.toDp() }
    LaneRow(
        lanes,
        Modifier.padding(top = 8.dp, bottom = 12.dp),
        stop = 0,
        stopAt = line / 2 + 2.dp,
        gutter = Lanes.Single,
        faceSize = 44.dp,
        face = { Face(contact, 44.dp) },
    ) {
        NameText(contact.name, Modifier.fillMaxWidth().padding(end = Side).semantics { heading() }, style = style, maxLines = 3)
    }
}

@Composable
private fun Message(lanes: Lanes, m: StoredMessage, onOpen: () -> Unit) {
    val top = 10.dp
    val stopAt = top + with(LocalDensity.current) { MaterialTheme.typography.bodyLarge.lineHeight.toDp() } / 2
    LaneRow(lanes, stop = 0, stopAt = stopAt, gutter = Lanes.Single) {
        Column(Modifier.fillMaxWidth().pressable(label = "Open chat", onClick = onOpen).padding(end = Side, top = top, bottom = top)) {
            if (m.groupName != null) Text(m.groupName, style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink)
            Text(m.text, style = MaterialTheme.typography.bodyLarge, color = LocalBoard.current.ink)
            Row(Modifier.padding(top = 4.dp)) {
                Time(clock(m.time))
                Time(appLabel(m.packageName), Modifier.padding(start = 12.dp))
            }
        }
    }
}
