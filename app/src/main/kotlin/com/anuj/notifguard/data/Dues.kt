package com.anuj.notifguard.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** The box of text shared to the app to be reminded of. Nothing lists it but [Dues]. */
const val NOTE = "NOTE"

/** A message with a date still to come, or one he asked to be reminded of. */
data class DueItem(
    val id: Long,
    val box: String,
    val contactId: Long?,
    val packageName: String,
    val groupName: String?,
    val senderName: String,
    val text: String,
    val notificationKey: String,
    /** When the message came. */
    val time: Long,
    val due: Long?,
    val allDay: Boolean,
    val remind: Long?,
    /** A later message cancelled or moved it. */
    val changed: Boolean,
    /** When its due date was last reminded of. */
    val told: Long,
)

interface Dues {
    /** What is still to come, soonest first. Never anything from the vault. */
    fun all(): Flow<List<DueItem>>
    suspend fun drop(id: Long)

    /** False for a message that is gone, or in the vault. */
    suspend fun remind(id: Long, at: Long): Boolean

    /** A reminder of text that came from no message. */
    suspend fun note(text: String, at: Long): Boolean
    suspend fun reminded(id: Long)
    suspend fun told(id: Long, at: Long)
}

object NoDues : Dues {
    override fun all(): Flow<List<DueItem>> = flowOf(emptyList())
    override suspend fun drop(id: Long) = Unit
    override suspend fun remind(id: Long, at: Long) = false
    override suspend fun note(text: String, at: Long) = false
    override suspend fun reminded(id: Long) = Unit
    override suspend fun told(id: Long, at: Long) = Unit
}
