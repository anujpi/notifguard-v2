package com.anuj.notifguard.ui.screens

import com.anuj.notifguard.ui.components.ButtonTone
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.SeenSender
import com.anuj.notifguard.ui.appLabel
import com.anuj.notifguard.ui.components.Field
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.RowText
import com.anuj.notifguard.ui.components.Sheet
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.SocketCheck
import com.anuj.notifguard.ui.components.dissolve
import com.anuj.notifguard.ui.stamp

/** Everyone who has written recently; ticking them is how identities are usually linked. */
@Composable
fun LinkSheet(
    graph: AppGraph,
    visible: Boolean,
    draft: Contact,
    contacts: List<Contact>,
    onClose: () -> Unit,
    onType: () -> Unit,
    /** Only this app's chats. */
    from: String? = null,
    onLink: (List<SeenSender>) -> Unit,
) {
    val seen by remember(graph) { graph.repository.seenSenders() }.collectAsStateWithLifecycle(emptyList())
    var query by remember(visible) { mutableStateOf("") }
    var chosen by remember(visible) { mutableStateOf(emptySet<Long>()) }
    val group = draft.kind == ContactKind.GROUP
    val picked = draft.tier == Tier.PICKED
    // A person with nothing linked yet may turn out to be a group. With chats linked, changing would strand them.
    val both = picked && !group && draft.handles.isEmpty()
    val fitting = seen.filter { (it.isGroup == group || both) && (from == null || AppNames.samePackage(it.packageName, from)) }
    fun named(sender: SeenSender) = sender.displayName.contains(query.trim(), ignoreCase = true)
    val shown = fitting.filter(::named)
    val hiddenGroup = picked && !group && !both && query.isNotBlank() && seen.any { it.isGroup && named(it) }
    val byApp = shown.groupBy { it.packageName }
    Sheet(visible, if (group) "Recent groups" else "Recent chats", onClose) {
        if (fitting.isEmpty()) {
            Note(
                if (from != null && seen.isNotEmpty()) "No one from ${appLabel(from)} yet. When they send you a message, they will be listed here."
                else if (group) "No groups seen yet. When one sends a message, it will be listed here."
                else "No one seen yet. Ask them to send you a message, then come back.",
                Modifier.padding(horizontal = Side, vertical = 16.dp),
            )
            PlateButton("Type it in", Modifier.fillMaxWidth().padding(horizontal = Side), ButtonTone.FLAT, onClick = onType)
        } else {
            Field(query, { query = it }, "Search names", Modifier.padding(horizontal = Side, vertical = 8.dp))
            val list = rememberLazyListState()
            LazyColumn(
                Modifier.weight(1f, fill = false).heightIn(max = 440.dp).dissolve({ list.canScrollBackward }, { list.canScrollForward }),
                state = list,
            ) {
                byApp.forEach { (app, senders) ->
                    item(key = app) { Heading(appLabel(app), Modifier.padding(start = Side, end = Side, top = 20.dp, bottom = 4.dp)) }
                    items(senders, key = { it.id }) { sender ->
                        val on = sender.id in chosen
                        val owner = contacts.firstOrNull { c ->
                            c.tier == Tier.PICKED && c.id != draft.id && sender.handles.any { it in c.handles }
                        }
                        val linked = sender.handles.isNotEmpty() && draft.handles.containsAll(sender.handles)
                        Row(
                            Modifier.fillMaxWidth()
                                .toggleable(on || linked, enabled = !linked, role = Role.Checkbox) { ticked ->
                                    // People or groups, not both: a contact is one or the other.
                                    val same = chosen.filter { id -> seen.any { it.id == id && it.isGroup == sender.isGroup } }.toSet()
                                    chosen = if (ticked) same + sender.id else chosen - sender.id
                                }
                                .heightIn(min = 56.dp).padding(horizontal = Side, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RowText(
                                sender.displayName,
                                when {
                                    linked -> "Already linked here"
                                    owner != null -> "Also linked to ${owner.name}"
                                    sender.isGroup && !group -> "Group, ${stamp(sender.lastSeen)}"
                                    else -> stamp(sender.lastSeen)
                                },
                                Modifier.weight(1f),
                            )
                            SocketCheck(on || linked, Modifier.padding(start = 16.dp))
                        }
                    }
                }
                if (hiddenGroup) item { Note("Looking for a group? Choose Group first.", Modifier.padding(Side)) }
                else if (shown.isEmpty()) item { Note("No one by that name.", Modifier.padding(Side)) }
            }
            // The room is kept, so the list doesn't move under his finger when the first one is ticked.
            Box(Modifier.fillMaxWidth().heightIn(min = 63.dp).padding(horizontal = Side).padding(top = 12.dp)) {
                if (chosen.isNotEmpty()) PlateButton(
                    if (chosen.size == 1) "Link 1 chat" else "Link ${chosen.size} chats",
                    Modifier.fillMaxWidth(),
                ) { onLink(seen.filter { it.id in chosen }) }
            }
        }
    }
}
