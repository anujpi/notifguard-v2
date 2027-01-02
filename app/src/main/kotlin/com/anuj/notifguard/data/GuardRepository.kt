package com.anuj.notifguard.data

import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Decision
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.Sample
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

enum class Box { INBOX, QUIET, VAULT }

data class StoredMessage(
    val id: Long,
    val box: Box,
    val contactId: Long?,
    val packageName: String,
    /** Group name, or null for a direct message. */
    val groupName: String?,
    val senderName: String,
    val text: String,
    val time: Long,
    val read: Boolean,
    /** Notification this came from; ActionStore uses it to open the chat. */
    val notificationKey: String,
    /** He wrote it himself, from here. */
    val mine: Boolean = false,
)

/**
 * Where an answer to somebody goes. [group] null for a chat with just them. [key] is the notification it came in:
 * two numbers of theirs in one app, or two groups of one name, are different chats.
 */
data class Chat(val contactId: Long, val packageName: String, val group: String?, val key: String)

val StoredMessage.chat: Chat? get() = contactId?.let { Chat(it, packageName, groupName, notificationKey) }

/** Someone or some group that has notified before; tapped to link into the identity table. */
data class SeenSender(
    val id: Long,
    val packageName: String,
    val displayName: String,
    val isGroup: Boolean,
    val handles: List<Handle>,
    val lastSeen: Long,
)

data class DebugEntry(
    val id: Long,
    val time: Long,
    val raw: RawNotification,
    val reason: String,
    /** The same with every real value replaced, ready to share; null for an entry from before there was one. */
    val sample: Sample? = null,
)

/** A notification as it really was and what was done with it, to make the shareable copy from. Never stored. */
data class Seen(
    val raw: RawNotification,
    val contacts: List<Contact>,
    val settings: GuardSettings,
    val replay: Boolean,
    val active: List<RawNotification>,
    val decision: Decision,
)

/** How much of one contact's is unread, and when the newest of it came. */
data class Unread(val contactId: Long, val count: Int, val newest: Long)

private val NEVER_DAMAGED: StateFlow<Boolean> = MutableStateFlow(false)
private val NEVER_LOCKED: StateFlow<Boolean> = MutableStateFlow(false)

/** The only door between the UI/service and storage. */
interface GuardRepository {
    val contacts: StateFlow<List<Contact>>
    val settings: StateFlow<GuardSettings>

    /**
     * True while what is saved can't be read, because the phone hasn't given the key. [contacts] is empty then
     * and says nothing about who anyone is, so nothing may be held back on the strength of it.
     *
     * Also true while [damaged] with nobody left in [contacts] who could be read.
     */
    val locked: StateFlow<Boolean> get() = NEVER_LOCKED

    /** Something that was saved is lost or can't be read, and he has not yet brought it back or started over. */
    val damaged: StateFlow<Boolean> get() = NEVER_DAMAGED

    suspend fun clearDamaged() {}

    /** Waits until contacts and settings are loaded from disk. */
    suspend fun awaitReady()

    /** The contact's id, or 0 when nothing could be saved. Someone no longer private gets their vault back in the Inbox. */
    suspend fun saveContact(contact: Contact): Long
    /** Their vault goes with them. */
    suspend fun deleteContact(id: Long)

    /** [from] turned out to be [into], who is private: everything kept of theirs goes to the vault under [into], and [from] goes. */
    suspend fun fold(from: Long, into: Long)

    /** Everything filed under [id] goes to the vault, still theirs, before a namesake is saved and takes it by name. */
    suspend fun tuck(id: Long)
    suspend fun updateSettings(change: (GuardSettings) -> GuardSettings)

    /** Newest first. VAULT rows are decrypted on read. */
    fun messages(box: Box): Flow<List<StoredMessage>>
    fun unreadCount(box: Box): Flow<Int>

    /** The newest message of each contact in [box], newest first. */
    fun latest(box: Box): Flow<List<StoredMessage>> = messages(box).map { all -> all.filter { it.contactId != null }.distinctBy { it.contactId } }

    /** [unreadCount] leaving out what is filed under [except]. */
    fun unreadCount(box: Box, except: Set<Long>): Flow<Int> = messages(box).map { all -> all.count { !it.read && (it.contactId == null || it.contactId !in except) } }

    /** The last [limit] from one app in [box] that are no later than [until], newest first. */
    suspend fun recent(box: Box, packageName: String, until: Long, limit: Int): List<StoredMessage> =
        messages(box).first().filter { it.packageName == packageName && it.time <= until }.take(limit)

    /** The apps that anything in [box] came from. */
    fun apps(box: Box): Flow<List<String>> = messages(box).map { all -> all.map { it.packageName }.distinct() }

    /** For whoever only counts: nothing has to be read to answer it. */
    fun unreadByContact(box: Box): Flow<List<Unread>> = messages(box).map { all ->
        all.filter { !it.read }.groupBy { it.contactId }.mapNotNull { (contactId, theirs) ->
            contactId?.let { Unread(it, theirs.size, theirs.maxOf { message -> message.time }) }
        }.sortedBy { it.contactId }
    }.distinctUntilChanged()
    suspend fun addMessages(messages: List<StoredMessage>)
    /** [packageName] narrows it to one app. */
    suspend fun markRead(box: Box, contactId: Long? = null, packageName: String? = null)

    /** Only what came from [chat], and not what they wrote elsewhere. */
    suspend fun markRead(box: Box, chat: Chat)

    /** Takes out the line kept for a message whose words have come after all, if that was since [from]. */
    suspend fun dropWordless(contactId: Long, packageName: String, from: Long)
    /** Everything in [box], or only what came from [contactId]. */
    suspend fun clear(box: Box, contactId: Long? = null)

    /** Most recent first; never includes senders that belong to a private contact. */
    fun seenSenders(): Flow<List<SeenSender>>
    suspend fun recordSeen(sender: SeenSender)

    fun debugLog(): Flow<List<DebugEntry>>
    /** [raw] has private people masked. [seen] is only turned into the shareable copy, and dropped. */
    suspend fun logRaw(raw: RawNotification, reason: String, seen: Seen? = null)
    suspend fun clearDebugLog()

    /** The chats he hasn't picked that he opens and answers. */
    val habits: Habits get() = NoHabits

    /** Due dates and reminders. */
    val dues: Dues get() = NoDues

    /** Switches back on whoever, and the guard itself, if it was only off until [now]. */
    suspend fun plugBack(now: Long) {
        if (settings.value.at(now) != settings.value) updateSettings { it.at(now) }
        contacts.value.forEach { if (it.at(now) != it) saveContact(it.at(now)) }
    }

    /** The next time [plugBack] has something to do, or null. */
    fun nextBack(): Flow<Long?> = combine(contacts, settings) { people, set ->
        (people.filter { !it.enabled }.mapNotNull { it.backAt } + listOfNotNull(set.guardBackAt.takeIf { !set.guardOn })).minOrNull()
    }.distinctUntilChanged()
}

/** Does it on time for as long as this runs. Looks at the clock now and then: a wait alone stands still while the phone sleeps. */
suspend fun GuardRepository.keepTime(clock: () -> Long = System::currentTimeMillis) {
    awaitReady()
    nextBack().collectLatest { at ->
        if (at == null) return@collectLatest
        while (true) {
            val left = at - clock()
            if (left <= 0) break
            delay(left.coerceAtMost(30_000))
        }
        // Not stopped halfway by the change it makes.
        withContext(NonCancellable) { plugBack(clock()) }
    }
}

/** Stands where a message's notification would be named, when only the name on it said whose it is. */
const val POSED = ""
