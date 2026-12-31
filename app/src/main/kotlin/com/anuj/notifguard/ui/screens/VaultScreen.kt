package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import com.anuj.notifguard.ui.appLabel
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box as MessageBox
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.VaultLock
import com.anuj.notifguard.ui.clock
import com.anuj.notifguard.ui.components.Appear
import com.anuj.notifguard.ui.components.Avatar
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Empty
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.GlyphIcon
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.Orb
import com.anuj.notifguard.ui.components.PillButton
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TopBar
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.dayLabel
import com.anuj.notifguard.ui.dayOf
import com.anuj.notifguard.ui.theme.GuardColors
import com.anuj.notifguard.ui.theme.LocalReducedMotion
import com.anuj.notifguard.ui.theme.colors

/** Shows [content] only after the phone's owner proves it is them. */
@Composable
fun Gate(vault: VaultLock, onBack: () -> Unit, content: @Composable () -> Unit) {
    // Not lifecycle-aware: a lock taken on the way out must be known before the first frame back.
    val unlocked by vault.unlocked.collectAsState()
    // Ask by itself once, on the way in. Leaving locks again, and that must not bring the prompt back.
    var asked by rememberSaveable { mutableStateOf(vault.unlocked.value) }
    // Unlocking fades in; locking cuts, so nothing private lingers on screen.
    val transition: AnimatedContentTransitionScope<Boolean>.() -> ContentTransform = {
        if (targetState) fadeIn(spring(stiffness = 200f)) togetherWith fadeOut(spring(stiffness = 600f))
        else EnterTransition.None togetherWith ExitTransition.None
    }
    AnimatedContent(unlocked, transitionSpec = transition, label = "gate") { open ->
        if (open) content() else LockedDoor(vault, onBack, askNow = !asked) { asked = true }
    }
}

@Composable
private fun LockedDoor(vault: VaultLock, onBack: () -> Unit, askNow: Boolean, onAsked: () -> Unit) {
    val context = LocalContext.current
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
    Column(Modifier.fillMaxSize().background(GuardColors.Ink), horizontalAlignment = Alignment.CenterHorizontally) {
        TopBar(onBack)
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.size(240.dp).pressable(label = "Unlock", enabled = possible) { unlock() },
            contentAlignment = Alignment.Center,
        ) {
            Orb(Aura.ICE, 240.dp, energy = 0.08f)
            Box(Modifier.size(148.dp).border(1.dp, Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color(0x0AFFFFFF))), CircleShape))
            Box(Modifier.size(76.dp).clip(CircleShape).background(GuardColors.Ink.copy(alpha = 0.7f)), Alignment.Center) {
                GlyphIcon(Glyph.LOCK, tint = GuardColors.Text, size = 38.dp)
            }
        }
        Text("Only you", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.displayLarge, color = GuardColors.Text)
        Note(
            if (possible) error ?: "Your fingerprint or PIN opens this."
            else "Your phone has no screen lock. Set a PIN or fingerprint, then come back.",
            Modifier.padding(horizontal = 48.dp, vertical = 12.dp),
        )
        Spacer(Modifier.weight(1.3f))
        PillButton(
            if (possible) "Unlock" else "Open security settings",
            Modifier.navigationBarsPadding().padding(bottom = 32.dp).widthIn(min = 220.dp),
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
    val aura = contact?.aura ?: Aura.ICE
    val reduced = LocalReducedMotion.current
    val bloom = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { bloom.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 60f)) }

    Column(
        Modifier.fillMaxSize().background(GuardColors.Ink)
            .background(Brush.verticalGradient(0f to aura.colors.edge.copy(alpha = 0.18f), 0.45f to Color.Transparent)),
    ) {
        TopBar(back) {
            if (contact != null) PillButton("Edit", tone = ButtonTone.LINE) { go(Routes.editor(contact.id)) }
        }
        if (contact == null) {
            Empty("No private contact", "Add someone and choose Private to keep them in here.", aura = Aura.ICE)
            return@Column
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(contact, 112.dp, energy = bloom.value.coerceIn(0f, 1f))
            Text(contact.name, style = MaterialTheme.typography.displayMedium, fontStyle = FontStyle.Italic, color = aura.colors.core, textAlign = TextAlign.Center)
            Note("Kept here and nowhere else.", Modifier.padding(top = 4.dp, bottom = 8.dp))
        }
        val list = messages ?: return@Column
        if (list.isEmpty()) {
            Empty("Nothing yet", "When they write, it is taken out of your notifications and kept here.", aura = aura)
            return@Column
        }
        // Newest first from the store; reverseLayout puts the newest at the bottom.
        LazyColumn(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding(), reverseLayout = true, verticalArrangement = Arrangement.Top) {
            item { Spacer(Modifier.height(20.dp)) }
            items(list.size, key = { list[it].id }) { i ->
                val m = list[i]
                val older = list.getOrNull(i + 1)
                Appear(i) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = Side)) {
                        if (older == null || dayOf(older.time) != dayOf(m.time)) {
                            Note(dayLabel(dayOf(m.time)), Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp))
                        }
                        val shape = RoundedCornerShape(topStart = 8.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 22.dp)
                        Column(
                            Modifier
                                .padding(vertical = 4.dp)
                                .widthIn(max = 320.dp)
                                .pressable(label = "Open chat") { graph.chats.open(m.notificationKey, m.packageName) }
                                .clip(shape)
                                .background(aura.colors.edge.copy(alpha = 0.18f))
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                        ) {
                            if (m.groupName != null) Text(m.groupName, style = MaterialTheme.typography.labelMedium, color = aura.colors.core)
                            Text(m.text, style = MaterialTheme.typography.bodyLarge, color = GuardColors.Text)
                        }
                        Text(
                            "${clock(m.time)} · ${appLabel(m.packageName)}",
                            Modifier.padding(start = 4.dp, bottom = 4.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = GuardColors.Muted,
                        )
                    }
                }
            }
        }
    }
}
