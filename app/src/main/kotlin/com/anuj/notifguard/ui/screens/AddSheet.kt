package com.anuj.notifguard.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.TextCleaner
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.SeenSender
import com.anuj.notifguard.ui.Routes
import com.anuj.notifguard.ui.appLabel
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Field
import com.anuj.notifguard.ui.components.Heading
import com.anuj.notifguard.ui.components.LinkRow
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.RowText
import com.anuj.notifguard.ui.components.Sheet
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.SocketCheck
import com.anuj.notifguard.ui.components.dissolve
import com.anuj.notifguard.ui.components.pressable
import com.anuj.notifguard.ui.stamp
import com.anuj.notifguard.ui.theme.GreenBoard
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlinx.coroutines.launch

/** In the place of an app in [Routes.editorFrom]: a new private person. */
internal const val NEW_PRIVATE = "private"

/** Adding someone: a tap on a recent chat plugs them in. Private people are nowhere in here. */
@Composable
fun AddSheet(graph: AppGraph, visible: Boolean, onClose: () -> Unit, go: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val contacts by graph.repository.contacts.collectAsStateWithLifecycle()
    val locked by graph.repository.locked.collectAsStateWithLifecycle()
    val seen by remember(graph) { graph.repository.seenSenders() }.collectAsStateWithLifecycle(emptyList())
    var added by rememberSaveable { mutableStateOf<Long?>(null) }
    var saving by remember { mutableStateOf(false) }
    var query by remember(visible) { mutableStateOf("") }
    LaunchedEffect(visible) { if (!visible) added = null }

    fun leaveFor(route: String) {
        onClose()
        go(route)
    }
    fun plugIn(contact: Contact) {
        if (saving) return
        saving = true
        scope.launch {
            val id = graph.repository.saveContact(contact)
            if (id != 0L) added = id
            saving = false
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val (name, number) = result.data?.data?.let { context.phoneRow(it) } ?: return@rememberLauncherForActivityResult
        val now = graph.repository.contacts.value
        val handles = bookHandles(name, number)
        val owner = now.firstOrNull { c -> c.tier == Tier.PICKED && c.kind == ContactKind.PERSON && handles.any(c::knows) }
        if (owner != null) leaveFor(Routes.editor(owner.id))
        else if (handles.isNotEmpty()) plugIn(Contact(name = name.ifBlank { number }, handles = yielding(handles, now), aura = nextAura(now)))
    }

    val private = contacts.filter { it.tier == Tier.PRIVATE }
    val open = seen.filter { sender -> private.none { it.recognises(sender) } }.sortedByDescending { it.lastSeen }
    val often = rememberOften(graph, visible, contacts, open)
    fun named(sender: SeenSender) = sender.displayName.contains(query.trim(), ignoreCase = true)
    val shown = open.filter { sender -> named(sender) && often.none { it.sameChat(sender) } }
    val top = often.filter(::named)

    val others: @Composable () -> Unit = {
        LinkRow("From your contacts", "Pick one person") { runCatching { pick.launch(Intent(Intent.ACTION_PICK, Phone.CONTENT_URI)) } }
        LinkRow("Type it in", "Their name or number") { leaveFor(Routes.editor(0)) }
        LinkRow("Someone private", "Hidden behind your lock") { leaveFor(Routes.editorFrom(NEW_PRIVATE)) }
    }
    // A phone on its side has no height to hold them under the list, so there they scroll with it.
    val low = LocalConfiguration.current.screenHeightDp < 560

    CompositionLocalProvider(LocalBoard provides GreenBoard) {
        Sheet(visible, "Add someone", onClose) {
            if (open.size > SEARCH_FROM) Field(query, { query = it }, "Search names", Modifier.padding(horizontal = Side, vertical = 8.dp))
            val list = rememberLazyListState()
            LazyColumn(Modifier.weight(1f, fill = false).dissolve({ list.canScrollBackward }, { list.canScrollForward }), state = list) {
                if (open.isEmpty() && often.isEmpty()) item {
                    Note("No one seen yet. When someone sends you a message, they are listed here.", Modifier.padding(horizontal = Side, vertical = 16.dp))
                } else if (shown.isEmpty() && top.isEmpty()) item { Note("No one by that name.", Modifier.padding(Side)) }
                fun tapped(sender: SeenSender, owner: Contact?) {
                    if (owner != null) leaveFor(Routes.editor(owner.id))
                    else plugIn(pickedFrom(sender, graph.repository.contacts.value))
                }
                fun rows(key: String, title: @Composable () -> String, senders: List<SeenSender>) {
                    item(key = key) { Heading(title(), Modifier.padding(start = Side, end = Side, top = 20.dp, bottom = 4.dp)) }
                    items(senders, key = { "$key:${it.id}:${it.isGroup}:${it.displayName}" }) { sender ->
                        val owner = contacts.firstOrNull { it.tier == Tier.PICKED && it.recognises(sender) }
                        ChatRow(sender, owner != null) { tapped(sender, owner) }
                    }
                }
                if (top.isNotEmpty()) rows("often", { "You open these most" }, top)
                shown.groupBy { it.packageName }.forEach { (app, senders) -> rows(app, { appLabel(app) }, senders) }
                if (low) item { others() }
            }
            Added(contacts.firstOrNull { it.id == added }?.name, locked) {
                val id = added ?: return@Added
                added = null
                scope.launch { graph.repository.deleteContact(id) }
            }
            if (!low) others()
        }
    }
}

/** The search field is for a list too long to look through. */
private const val SEARCH_FROM = 5

@Composable
private fun ChatRow(sender: SeenSender, picked: Boolean, onTap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(onClick = onTap).semantics(mergeDescendants = true) {}.heightIn(min = 56.dp).padding(horizontal = Side, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(
            sender.displayName,
            if (picked) "Can reach you" else if (sender.isGroup) "Group, ${stamp(sender.lastSeen)}" else stamp(sender.lastSeen),
            Modifier.weight(1f),
        )
        SocketCheck(picked, Modifier.padding(start = 16.dp))
    }
}

/** Who was just plugged in. Its room is kept, so the list stays under his finger. */
@Composable
private fun Added(name: String?, locked: Boolean, undo: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = Side, end = Side - 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (locked) Note("NotifGuard can't read what it saved, so this can't be saved yet.", color = LocalBoard.current.ink)
        else if (name != null) {
            Note("$name can reach you", Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, color = LocalBoard.current.ink)
            PlateButton("Undo", tone = ButtonTone.TEXT, onClick = undo)
        }
    }
}

/** Name and number of the one row he tapped in the system's picker, which lends the right to read just that. */
private fun Context.phoneRow(uri: Uri): Pair<String, String>? = runCatching {
    contentResolver.query(uri, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0).orEmpty().trim() to it.getString(1).orEmpty().trim() else null
    }
}.getOrNull()

private fun bookHandles(name: String, number: String): List<Handle> = listOfNotNull(
    number.takeIf { TextCleaner.phone(it) != null }?.let { Handle(null, HandleType.PHONE, it) },
    name.takeIf { it.isNotEmpty() }?.let { Handle(null, HandleType.NAME, it) },
)

/**
 * What a new picked person may be known by. Where a private person shares any of it, only what they share is kept:
 * then the two tie and the private one wins, so nothing of theirs can show as this one's. Nothing on screen differs.
 */
private fun yielding(handles: List<Handle>, contacts: List<Contact>): List<Handle> {
    val shared = handles.filter { handle -> contacts.any { it.tier == Tier.PRIVATE && it.knows(handle) } }
    return shared.ifEmpty { handles }
}

internal fun Contact.recognises(sender: SeenSender): Boolean =
    sender.isGroup == (kind == ContactKind.GROUP) &&
        (sender.handles + Handle(sender.packageName, HandleType.NAME, sender.displayName)).any(::knows)

/** Somebody new from a recent chat, as one tap plugs them in. */
internal fun pickedFrom(sender: SeenSender, contacts: List<Contact>): Contact =
    Contact(name = "", aura = nextAura(contacts)).linked(listOf(sender)).let { it.copy(handles = yielding(it.handles, contacts)) }

private val written = setOf(HandleType.NAME, HandleType.USERNAME, HandleType.PHONE)

/** Whether [handle] is a way this one is already recognised. */
private fun Contact.knows(handle: Handle): Boolean {
    // As the matcher does: the name counts for the private person, and for whoever has nothing linked.
    val own = if (handles.isEmpty() || tier == Tier.PRIVATE) handles + Handle(null, HandleType.NAME, name) else handles
    val app = handle.packageName
    return own.any { mine ->
        if (app != null && !AppNames.handleApplies(mine, app, tier)) false
        else if (mine.type in written && handle.type in written) {
            val phone = TextCleaner.phone(mine.value)
            TextCleaner.key(mine.value.removePrefix("@")) == TextCleaner.key(handle.value.removePrefix("@")) ||
                (phone != null && phone == TextCleaner.phone(handle.value))
        } else mine.type == handle.type && mine.value == handle.value
    }
}
