package com.anuj.notifguard.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.Likeness
import com.anuj.notifguard.core.TextCleaner
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.linking
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.data.SeenSender
import com.anuj.notifguard.ui.components.ButtonTone
import com.anuj.notifguard.ui.components.Note
import com.anuj.notifguard.ui.components.PlateButton
import com.anuj.notifguard.ui.components.Side
import com.anuj.notifguard.ui.components.TextReach
import com.anuj.notifguard.ui.discreet
import com.anuj.notifguard.ui.theme.LocalBoard
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What linking a chat did, kept to say so and to take it back. [before] is null for somebody it made new. */
data class Linked(val sender: SeenSender, val id: Long, val name: String, val before: Contact?)

/** Saves at once, without the editor. Lives as long as the page does. */
class LinkedChats : ViewModel() {
    var done by mutableStateOf(emptyMap<Long, Linked>())
        private set
    private val busy = mutableSetOf<Long>()

    /** Links [sender] to [onto], or to a new contact of their own. Switched on, if they were off. */
    fun link(repository: GuardRepository, sender: SeenSender, onto: Contact?) {
        if (!busy.add(sender.id)) return
        viewModelScope.launch(NonCancellable) {
            val all = repository.contacts.value
            val before = onto?.let { o -> all.firstOrNull { it.id == o.id } }
            val now = System.currentTimeMillis()
            val next = before?.linking(sender.handles)?.let { if (it.standing(now).enabled) it else it.turned(true, now) }
                ?: Contact(
                    name = sender.displayName,
                    kind = if (sender.isGroup) ContactKind.GROUP else ContactKind.PERSON,
                    handles = sender.handles,
                    aura = nextAura(all),
                )
            val id = repository.saveContact(next)
            if (id != 0L) done = done + (sender.id to Linked(sender, id, next.name, before))
            busy.remove(sender.id)
        }
    }

    /** Takes out only what linking put in, so a change made since stays. */
    fun undo(repository: GuardRepository, linked: Linked) {
        done = done - linked.sender.id
        viewModelScope.launch(NonCancellable) {
            val before = linked.before ?: return@launch repository.deleteContact(linked.id)
            val now = repository.contacts.value.firstOrNull { it.id == linked.id } ?: return@launch
            val added = (linked.sender.handles - before.handles.toSet()).toSet()
            repository.saveContact(now.copy(handles = now.handles - added, enabled = before.enabled, backAt = before.backAt, upUntil = before.upUntil))
        }
    }
}

/** Whoever wrote the chat called [title] in one app. Of two with one name nobody can say which it was. */
fun List<SeenSender>.wrote(packageName: String, title: String, isGroup: Boolean) = filter {
    it.packageName == packageName && it.isGroup == isGroup && TextCleaner.key(it.displayName) == TextCleaner.key(title) && it.handles.isNotEmpty()
}.singleOrNull()

/** Somebody private's chat. Nothing is offered for it that wasn't before, so nothing says whose it is. */
fun SeenSender.isPrivate(contacts: List<Contact>) = contacts.any { c ->
    c.tier == Tier.PRIVATE && (handles.any { it in c.handles } || TextCleaner.key(displayName) == TextCleaner.key(c.name))
}

private fun no(contact: Contact, sender: SeenSender) = "${contact.id}:${sender.id}"

/** The one picked person this chat's name resembles, unless he has said it isn't them. */
fun likely(sender: SeenSender, contacts: List<Contact>, settings: GuardSettings) =
    Likeness.of(sender.displayName, sender.isGroup, contacts).filterNot { no(it, sender) in settings.notThem }.singleOrNull()

/** Under a chat in the Quiet box: link it to somebody new, or to somebody picked already. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinkChat(
    sender: SeenSender,
    contacts: List<Contact>,
    settings: GuardSettings,
    modifier: Modifier,
    link: (Contact?) -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val picked = contacts.filter { it.tier == Tier.PICKED && (it.kind == ContactKind.GROUP) == sender.isGroup }
    val likely = likely(sender, contacts, settings)
    Column(modifier) {
        if (likely != null) FlowRow {
            Question("Is this ${likely.name}?", Modifier.align(Alignment.CenterVertically))
            PlateButton("Yes", tone = ButtonTone.TEXT) { link(likely) }
        }
        FlowRow(Modifier.fillMaxWidth()) {
            PlateButton(if (sender.isGroup) "Let this group reach you" else "Let them reach you", tone = ButtonTone.TEXT) { link(null) }
            if (picked.isNotEmpty()) PlateButton(if (sender.isGroup) "It's a group I picked" else "It's someone I picked", tone = ButtonTone.TEXT) { picking = !picking }
        }
        if (picking) picked.forEach { c ->
            PlateButton(c.name, Modifier.heightIn(min = 48.dp), ButtonTone.TEXT) { link(c) }
        }
    }
}

@Composable
internal fun Question(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier.padding(horizontal = TextReach),
    style = MaterialTheme.typography.bodyLarge,
    color = LocalBoard.current.ink,
)

/** What was done, and the way back. */
@Composable
fun LinkedNote(said: String, undo: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Note(said, Modifier.padding(horizontal = TextReach).padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
        PlateButton("Undo", tone = ButtonTone.TEXT, onClick = undo)
    }
}

/**
 * Picked people who have never been heard from, each with a chat in the Quiet box that may be theirs. Somebody is
 * heard from once a message of theirs came in, or a chat that matches them has written.
 *
 * Home is opened all the time, so nothing is read for this while everybody has a message there: [heard] is null
 * until that is known. Of the Quiet box only a few rows around when a likely chat last wrote are opened.
 * [held] changes when the box does.
 */
@Composable
fun rememberUnheard(graph: AppGraph, contacts: List<Contact>, heard: Set<Long?>?, held: Int?): Map<Long, SeenSender?> {
    val settings by graph.repository.settings.collectAsStateWithLifecycle()
    // Not before the count is there as well, or the box is looked through twice.
    val quiet = if (heard == null || held == null) emptyList() else contacts.filter { it.tier == Tier.PICKED && it.id !in heard }
    val found = remember(graph, contacts, quiet, settings.notThem, held) {
        if (quiet.isEmpty()) flowOf(emptyMap())
        else graph.repository.seenSenders().map { unheard(graph.repository, contacts, quiet, it, settings) }
    }.collectAsStateWithLifecycle(emptyMap())
    return if (quiet.isEmpty()) emptyMap() else found.value
}

private suspend fun unheard(
    repository: GuardRepository,
    contacts: List<Contact>,
    quiet: List<Contact>,
    seen: List<SeenSender>,
    settings: GuardSettings,
): Map<Long, SeenSender?> {
    val never = quiet.filter { c -> seen.none { c.knows(it) } }
    if (never.isEmpty()) return emptyMap()
    val chats = seen.sortedByDescending { it.lastSeen }.filter { s ->
        seen.wrote(s.packageName, s.displayName, s.isGroup) == s && !s.isPrivate(contacts) &&
            contacts.none { it.tier == Tier.PICKED && it.knows(s) }
    }
    return never.associate { c ->
        c.id to chats.firstOrNull { likely(it, contacts, settings)?.id == c.id && repository.holds(it, contacts) }
    }
}

/** Whether the chat is in the Quiet box still. Its last message there is at most a moment later than [SeenSender.lastSeen]. */
private suspend fun GuardRepository.holds(sender: SeenSender, contacts: List<Contact>): Boolean {
    val around = recent(Box.QUIET, sender.packageName, sender.lastSeen + CLOCKS_APART, NEAR)
    val title = TextCleaner.key(sender.displayName)
    return discreet(around, contacts).any { (it.groupName != null) == sender.isGroup && TextCleaner.key(it.groupName ?: it.senderName) == title }
}

private const val NEAR = 20
private const val CLOCKS_APART = 60_000L

private fun Contact.knows(sender: SeenSender): Boolean {
    if ((kind == ContactKind.GROUP) != sender.isGroup) return false
    val name = TextCleaner.key(sender.displayName)
    // With nothing linked, the name alone is what matches.
    if (handles.isEmpty()) return TextCleaner.key(this.name) == name
    return handles.any { own ->
        own in sender.handles || (own.type == HandleType.NAME || own.type == HandleType.USERNAME) &&
            own.packageName.let { it == null || AppNames.samePackage(it, sender.packageName) } && TextCleaner.key(own.value.removePrefix("@")) == name
    }
}

/** Under the Home row of somebody not heard from: the chat that may be theirs, or that it was linked just now. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MaybeThem(graph: AppGraph, c: Contact, chat: SeenSender?, modifier: Modifier) {
    val linked = viewModel { LinkedChats() }
    val done = linked.done.values.firstOrNull { it.id == c.id }
    val scope = linked.viewModelScope
    val within = modifier.fillMaxWidth().padding(start = Side - TextReach, bottom = 12.dp)
    if (done != null) LinkedNote("${c.name} can reach you now", { linked.undo(graph.repository, done) }, within)
    else if (chat != null) Column(within) {
        Question("Is \"${chat.displayName}\" in the Quiet box ${c.name}?")
        FlowRow {
            PlateButton("Yes", tone = ButtonTone.TEXT) { linked.link(graph.repository, chat, c) }
            PlateButton("No", tone = ButtonTone.TEXT) {
                scope.launch(NonCancellable) { graph.repository.updateSettings { it.copy(notThem = it.notThem + no(c, chat)) } }
            }
        }
    }
}
