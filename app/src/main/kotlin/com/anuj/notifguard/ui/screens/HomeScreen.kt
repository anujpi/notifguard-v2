package com.anuj.notifguard.ui.screens

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.BoxWithConstraints
import com.anuj.notifguard.ui.appLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AccessStatus
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box as MessageBox
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.TabBarSpace
import com.anuj.notifguard.ui.components.Appear
import com.anuj.notifguard.ui.components.Avatar
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.GlyphIcon
import com.anuj.notifguard.ui.components.GuardOrb
import com.anuj.notifguard.ui.components.Hairline
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.Orb
import com.anuj.notifguard.ui.components.PillButton
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.discreet
import com.anuj.notifguard.ui.sharedOrb
import com.anuj.notifguard.ui.stamp
import com.anuj.notifguard.ui.theme.GuardColors
import com.anuj.notifguard.ui.theme.colors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Read on every resume, and once more shortly after: the listener takes a moment to reconnect. */
@Composable
fun rememberAccess(graph: AppGraph): AccessStatus {
    var status by remember { mutableStateOf(graph.access.status()) }
    var resumes by remember { mutableStateOf(0) }
    LifecycleResumeEffect(graph) {
        status = graph.access.status()
        resumes++
        onPauseOrDispose {}
    }
    LaunchedEffect(resumes) {
        delay(1500)
        status = graph.access.status()
    }
    return status
}

private fun warningFor(status: AccessStatus): Pair<String, String>? = when {
    !status.notificationAccess -> "Nothing is guarded yet" to "Notification access is off."
    !status.listenerConnected -> "Android stopped listening" to "Turn notification access off and on again."
    !status.overlay -> "Banners can't show" to "Draw over other apps is off."
    else -> null
}

fun quietLine(on: Boolean, picked: List<Contact>): AnnotatedString = buildAnnotatedString {
    if (!on) {
        append("Everyone can reach you.")
        return@buildAnnotatedString
    }
    if (picked.isEmpty()) {
        append("Quiet. Pick who gets through.")
        return@buildAnnotatedString
    }
    append("Quiet, except for ")
    val shown = if (picked.size > 3) picked.take(2) else picked
    val rest = picked.size - shown.size
    shown.forEachIndexed { i, c ->
        if (i > 0) append(if (i == shown.lastIndex && rest == 0) " and " else ", ")
        withStyle(SpanStyle(color = c.aura.colors.core, fontStyle = FontStyle.Italic)) { append(c.name.replace(' ', '\u00A0')) }
    }
    if (rest > 0) append(" and $rest more")
    append(".")
}

@Composable
fun HomeScreen(graph: AppGraph, go: (String) -> Unit, tab: (String) -> Unit) {
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    val inbox by remember(graph) { graph.repository.messages(MessageBox.INBOX) }.collectAsStateWithLifecycle(emptyList())
    val quiet by remember(graph) { graph.repository.messages(MessageBox.QUIET) }.collectAsStateWithLifecycle(emptyList())
    val status = rememberAccess(graph)
    val scope = rememberCoroutineScope()
    val picked = contacts.filter { it.tier == Tier.PICKED }
    val active = picked.filter { it.enabled }
    val private = contacts.firstOrNull { it.tier == Tier.PRIVATE }
    val recent = remember(inbox, contacts) { discreet(inbox, contacts).take(4) }
    val quietCount = remember(quiet, contacts) { discreet(quiet, contacts).size }
    val unread = recent.filter { !it.read }.mapNotNull { it.contactId }.toSet()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()) {
        warningFor(status)?.let { (title, detail) -> Warning(title, detail) { go(Routes.SETUP) } }
        Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
            GuardOrb(
                on = settings.guardOn,
                auras = active.map { it.aura },
                onToggle = { on -> scope.launch { graph.repository.updateSettings { it.copy(guardOn = on) } } },
                diameter = 172.dp,
            )
        }
        Text(
            quietLine(settings.guardOn, active),
            Modifier.fillMaxWidth().padding(horizontal = 28.dp),
            style = MaterialTheme.typography.displayMedium.copy(fontSize = MaterialTheme.typography.displayMedium.fontSize * 0.87f, lineHeight = MaterialTheme.typography.displayMedium.lineHeight * 0.92f),
            color = GuardColors.Text,
            textAlign = TextAlign.Center,
        )
        Note(
            if (settings.guardOn) "Tap the light to let everyone in." else "Tap the light to go quiet.",
            Modifier.fillMaxWidth().padding(top = 10.dp).padding(horizontal = Side),
            align = TextAlign.Center,
        )
        Spacer(Modifier.height(30.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        val count = picked.size + (if (private != null) 2 else 1)
        val fits = (maxWidth - 16.dp) / count
        val cell = if (fits >= 72.dp) minOf(fits, 84.dp) else (maxWidth - 8.dp) / 4.5f
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        ) {
            picked.forEachIndexed { i, c ->
                Appear(i) {
                    Person(cell, c.name, "Edit ${c.name}", { go(Routes.editor(c.id)) }) {
                        Avatar(c, 64.dp, Modifier.sharedOrb(c.id), energy = if (!c.enabled) 0.1f else if (c.id in unread) 1f else 0.7f)
                    }
                }
            }
            if (private != null) Appear(picked.size) {
                Person(cell, "Private", "Open private messages", { go(Routes.VAULT) }) {
                    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                        Orb(Aura.ICE, 64.dp, energy = 0.15f)
                        Box(Modifier.size(30.dp).clip(CircleShape).background(GuardColors.Ink.copy(alpha = 0.72f)), Alignment.Center) {
                            GlyphIcon(Glyph.LOCK, tint = GuardColors.Text, size = 18.dp)
                        }
                    }
                }
            }
            Appear(picked.size + 1) {
                Person(cell, "Add", "Add someone", { go(Routes.editor(0)) }) {
                    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                        androidx.compose.foundation.Canvas(Modifier.size(46.dp)) {
                            drawCircle(
                                GuardColors.Muted.copy(alpha = 0.6f),
                                style = Stroke(1.2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 5.dp.toPx()))),
                            )
                        }
                        GlyphIcon(Glyph.PLUS, tint = GuardColors.Text, size = 20.dp)
                    }
                }
            }
        }
        }
        Spacer(Modifier.height(18.dp))
        Hairline(Modifier.padding(horizontal = Side))
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = Side), verticalAlignment = Alignment.CenterVertically) {
            Heading("Lately", Modifier.weight(1f))
            if (recent.isNotEmpty()) {
                Box(Modifier.heightIn(min = 48.dp).pressable { tab(Routes.INBOX) }, contentAlignment = Alignment.Center) {
                    Note("See all", color = GuardColors.Text)
                }
            }
        }
        if (recent.isEmpty()) {
            Note(
                if (picked.isEmpty()) "Add someone and their messages will gather here." else "Nothing yet. Messages from your people land here.",
                Modifier.padding(horizontal = Side, vertical = 8.dp),
            )
        } else {
            recent.forEachIndexed { i, m ->
                Appear(i + 3) {
                    MessageRow(m, contacts.firstOrNull { it.id == m.contactId }) {
                        graph.chats.open(m.notificationKey, m.packageName)
                        scope.launch { graph.repository.markRead(MessageBox.INBOX, m.contactId) }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().pressable { go(Routes.QUIET) }.heightIn(min = 56.dp).padding(horizontal = Side),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Note(
                when (quietCount) {
                    0 -> "The quiet box is empty"
                    1 -> "1 other message kept quiet"
                    else -> "$quietCount other messages kept quiet"
                },
                Modifier.weight(1f),
            )
            GlyphIcon(Glyph.NEXT, tint = GuardColors.Muted, size = 18.dp)
        }
        Spacer(Modifier.navigationBarsPadding().height(TabBarSpace))
    }
}

@Composable
private fun Warning(title: String, detail: String, onFix: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().pressable(onClick = onFix)
            .clip(shape).background(GuardColors.Danger.copy(alpha = 0.13f)).padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = GuardColors.Text)
            Note(detail)
        }
        PillButton("Fix", onClick = onFix)
    }
}

@Composable
private fun Person(width: Dp, name: String, label: String, onClick: () -> Unit, orb: @Composable () -> Unit) {
    Column(
        Modifier.width(width).pressable(onClick = onClick).semantics(mergeDescendants = true) { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        orb()
        Text(
            name,
            Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.labelMedium,
            color = GuardColors.Text,
            maxLines = 2,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One message from a picked person or group. Groups lead with the group's name. */
@Composable
fun MessageRow(m: StoredMessage, contact: Contact?, unread: Boolean = !m.read, time: String = stamp(m.time), onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(label = "Open chat", onClick = onClick).padding(start = 16.dp, end = Side, top = 9.dp, bottom = 9.dp),
    ) {
        if (contact != null) Avatar(contact, 48.dp, energy = if (unread) 1f else 0.5f)
        else Orb(Aura.ICE, 48.dp, energy = 0.2f)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(top = 3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        m.groupName ?: contact?.name ?: m.senderName,
                        Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleMedium,
                        color = GuardColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (unread) {
                        Box(
                            Modifier.padding(start = 8.dp).size(7.dp).clip(CircleShape)
                                .background(contact?.aura?.colors?.edge ?: GuardColors.Ember)
                                .semantics { contentDescription = "Unread" },
                        )
                    }
                }
                Text(time, style = MaterialTheme.typography.bodySmall, color = GuardColors.Muted, modifier = Modifier.padding(start = 12.dp))
            }
            val body = if (m.groupName != null) "${m.senderName}: ${m.text}" else m.text
            Text(body, style = MaterialTheme.typography.bodyMedium, color = if (unread) GuardColors.Text else GuardColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(appLabel(m.packageName), style = MaterialTheme.typography.bodySmall, color = GuardColors.Muted.copy(alpha = 0.75f))
        }
    }
}
