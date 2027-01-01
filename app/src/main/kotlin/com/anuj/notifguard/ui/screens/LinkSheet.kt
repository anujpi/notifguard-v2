package com.anuj.notifguard.ui.screens

import com.anuj.notifguard.ui.appLabel
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.SocketCheck
import com.anuj.notifguard.ui.components.Sheet
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.stamp
import com.anuj.notifguard.ui.theme.LocalBoard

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
    Sheet(visible, if (group) "Recent groups" else "Recent chats", onClose) {
        if (fitting.isEmpty()) {
            Note(
                if (group) "No groups seen yet. When one sends a message, it will be listed here."
                else "No one seen yet. Ask them to send you a message, then come back.",
                Modifier.padding(horizontal = Side, vertical = 16.dp),
            )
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
                                .toggleable(on || linked, enabled = !linked, role = Role.Checkbox) { chosen = if (it) chosen + sender.id else chosen - sender.id }
                                .heightIn(min = 56.dp).padding(horizontal = Side, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(sender.displayName, style = MaterialTheme.typography.titleMedium, color = LocalBoard.current.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Note(
                                    when {
                                        linked -> "Already linked here"
                                        owner != null -> "Also linked to ${owner.name}"
                                        else -> stamp(sender.lastSeen)
                                    },
                                )
                            }
                            SocketCheck(on || linked, Modifier.padding(start = 16.dp))
                        }
                    }
                }
                if (shown.isEmpty()) item { Note("No one by that name.", Modifier.padding(Side)) }
            }
            PlateButton(
                when (chosen.size) {
                    0 -> "Tick who it is"
                    1 -> "Link 1 chat"
                    else -> "Link ${chosen.size} chats"
                },
                Modifier.fillMaxWidth().padding(horizontal = Side).padding(top = 12.dp),
                enabled = chosen.isNotEmpty(),
            ) { onLink(seen.filter { it.id in chosen }) }
        }
    }
}

/** How far content takes to disappear into a fixed bar, so a line of text is never sliced. */
internal val BarFade = 16.dp

/**
 * Fades a scrolling thing out at an edge that has more beyond it. It fades the content itself, not with a colour
 * over it, so a cord running behind is left whole.
 */
internal fun Modifier.dissolve(top: () -> Boolean = { false }, bottom: () -> Boolean = { false }): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val fade = BarFade.toPx()
        val from = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, fade)
        val to = Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - fade, size.height)
        onDrawWithContent {
            drawContent()
            if (top()) drawRect(from, size = Size(size.width, fade), blendMode = BlendMode.DstIn)
            if (bottom()) drawRect(to, Offset(0f, size.height - fade), Size(size.width, fade), blendMode = BlendMode.DstIn)
        }
    }
