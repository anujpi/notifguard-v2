package com.anuj.notifguard.data

import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Decision
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.Sample
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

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
)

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

/** The only door between the UI/service and storage. */
interface GuardRepository {
    val contacts: StateFlow<List<Contact>>
    val settings: StateFlow<GuardSettings>

    /** Waits until contacts and settings are loaded from disk. */
    suspend fun awaitReady()

    suspend fun saveContact(contact: Contact): Long
    suspend fun deleteContact(id: Long)
    suspend fun updateSettings(change: (GuardSettings) -> GuardSettings)

    /** Newest first. VAULT rows are decrypted on read. */
    fun messages(box: Box): Flow<List<StoredMessage>>
    fun unreadCount(box: Box): Flow<Int>
    suspend fun addMessages(messages: List<StoredMessage>)
    /** [packageName] narrows it to one app. */
    suspend fun markRead(box: Box, contactId: Long? = null, packageName: String? = null)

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
}
