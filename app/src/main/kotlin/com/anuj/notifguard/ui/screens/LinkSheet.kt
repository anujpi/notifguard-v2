package com.anuj.notifguard.ui.screens

import com.anuj.notifguard.ui.appLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.SeenSender
import com.anuj.notifguard.ui.components.Field
import com.anuj.notifguard.ui.components.Glyph
import com.anuj.notifguard.ui.components.GlyphIcon
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PillButton
import com.anuj.notifguard.ui.components.Sheet
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.stamp
import com.anuj.notifguard.ui.theme.GuardColors

/** Everyone who has written recently; ticking them is how identities are usually linked. */
@Composable
fun LinkSheet(
    graph: AppGraph,
    visible: Boolean,
    draft: Contact,
    contacts: List<Contact>,
    onClose: () -> Unit,
    onLink: (List<SeenSender>) -> Unit,
) {
    val seen by remember(graph) { graph.repository.seenSenders() }.collectAsStateWithLifecycle(emptyList())
    var query by remember(visible) { mutableStateOf("") }
    var chosen by remember(visible) { mutableStateOf(emptySet<Long>()) }
    val group = draft.kind == ContactKind.GROUP
    val fitting = seen.filter { it.isGroup == group }
    val shown = fitting.filter { it.displayName.contains(query.trim(), ignoreCase = true) }
    val byApp = shown.groupBy { it.packageName }
    Sheet(visible, if (group) "Recent groups" else "Recent senders", onClose) {
        if (fitting.isEmpty()) {
            Note(
                if (group) "No groups seen yet. When one sends a message, it will be listed here."
                else "No one seen yet. Ask them to send you a message, then come back.",
                Modifier.padding(horizontal = Side, vertical = 16.dp),
            )
        } else {
            Field(query, { query = it }, "Search names", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 440.dp)) {
                byApp.forEach { (app, senders) ->
                    item(key = app) { Note(appLabel(app), Modifier.padding(start = Side, end = Side, top = 12.dp, bottom = 4.dp)) }
                    items(senders, key = { it.id }) { sender ->
                        val on = sender.id in chosen
                        val owner = contacts.firstOrNull { c ->
                            c.tier == Tier.PICKED && c.id != draft.id && sender.handles.any { it in c.handles }
                        }
                        val linked = sender.handles.isNotEmpty() && draft.handles.containsAll(sender.handles)
                        Row(
                            Modifier.fillMaxWidth()
                                .toggleable(on || linked, enabled = !linked, role = Role.Checkbox) { chosen = if (it) chosen + sender.id else chosen - sender.id }
                                .heightIn(min = 56.dp).padding(horizontal = Side, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(sender.displayName, style = MaterialTheme.typography.titleMedium, color = GuardColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Note(
                                    when {
                                        linked -> "Already linked here"
                                        owner != null -> "Also linked to ${owner.name}"
                                        else -> stamp(sender.lastSeen)
                                    },
                                )
                            }
                            Box(
                                Modifier.size(24.dp).clip(CircleShape)
                                    .background(if (on) GuardColors.Text else GuardColors.Raised)
                                    .border(1.5.dp, if (on) GuardColors.Text else GuardColors.Muted, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (on || linked) GlyphIcon(Glyph.CHECK, tint = if (on) GuardColors.Ink else GuardColors.Muted, size = 16.dp)
                            }
                        }
                    }
                }
                if (shown.isEmpty()) item { Note("No one by that name.", Modifier.padding(Side)) }
            }
            PillButton(
                if (chosen.isEmpty()) "Tick who it is" else "Link ${chosen.size}",
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                enabled = chosen.isNotEmpty(),
            ) { onLink(seen.filter { it.id in chosen }) }
        }
    }
}
