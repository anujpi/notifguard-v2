package com.anuj.notifguard.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.DateChange
import com.anuj.notifguard.core.Dates
import com.anuj.notifguard.core.GuardSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json

private const val DATED = "box != 'VAULT' AND (remind IS NOT NULL OR due > :from) AND $FITS"

@Dao
interface DueDao {
    @Query("SELECT * FROM messages WHERE $DATED ORDER BY COALESCE(remind, due), id")
    fun coming(from: Long): Flow<List<MessageRow>>

    @Query("SELECT * FROM messages WHERE $DATED AND packageName = :packageName AND time <= :before")
    suspend fun earlier(from: Long, packageName: String, before: Long): List<MessageRow>

    @Query("SELECT * FROM messages WHERE id = :id AND box != 'VAULT' AND $FITS")
    suspend fun row(id: Long): MessageRow?

    @Query("UPDATE messages SET data = :data WHERE id = :id")
    suspend fun write(id: Long, data: ByteArray)

    @Query("UPDATE messages SET due = NULL, remind = NULL WHERE id = :id")
    suspend fun drop(id: Long)

    @Query("UPDATE messages SET remind = :at WHERE id = :id AND box != 'VAULT'")
    suspend fun remind(id: Long, at: Long?): Int

    /** What is hidden is reminded of by nothing. */
    @Query("UPDATE messages SET due = NULL, remind = NULL WHERE box = 'VAULT' AND (due IS NOT NULL OR remind IS NOT NULL)")
    suspend fun forgetVault()

    @Query("DELETE FROM messages WHERE box = 'NOTE' AND due IS NULL AND remind IS NULL")
    suspend fun sweepNotes()

    @Insert
    suspend fun insert(row: MessageRow)
}

class RoomDues internal constructor(
    private val dao: DueDao,
    private val crypto: Crypto,
    private val locked: Flow<Boolean>,
    private val contacts: () -> List<Contact>,
    private val settings: () -> GuardSettings,
    private val clock: () -> Long = System::currentTimeMillis,
) : Dues {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private fun open(row: MessageRow): MessagePayload? =
        crypto.decrypt(row.data)?.let { runCatching { json.decodeFromString(MessagePayload.serializer(), it) }.getOrNull() }

    private fun seal(payload: MessagePayload) = crypto.encrypt(json.encodeToString(MessagePayload.serializer(), payload))

    /**
     * The due time to store [message] with, if it says one, and [payload] to go with it. A message that cancels or
     * moves something said before in that chat marks that as changed.
     */
    internal suspend fun dated(message: StoredMessage, payload: MessagePayload): Pair<Long?, MessagePayload> {
        val none = null to payload
        if (message.box == Box.VAULT || message.mine || !settings().dueDates) return none
        if (Dates.namesPrivate(message.text, message.packageName, contacts())) return none
        val reading = Dates.read(message.text, message.time) ?: return none
        var date = reading.date
        if (reading.change != null) {
            val chat = message.groupName ?: message.senderName
            val same = dao.earlier(clock(), message.packageName, message.time).mapNotNull { row ->
                val before = open(row) ?: return@mapNotNull null
                if (row.due == null || (before.group ?: before.sender) != chat || before.topic != reading.topic) null else row to before
            }
            same.filter { !it.second.changed }.forEach { (row, before) -> dao.write(row.id, seal(before.copy(changed = true))) }
            val moved = reading.change == DateChange.POSTPONED
            date = date?.takeIf { new ->
                if (same.isEmpty()) moved || reading.topic == "class" else moved && same.none { it.first.due == new.at }
            }
        }
        return if (date == null) none else date.at to payload.copy(allDay = date.allDay, topic = reading.topic)
    }

    override fun all(): Flow<List<DueItem>> = dao.coming(clock()).combine(locked) { rows, _ -> rows.mapNotNull(::item) }.flowOn(Dispatchers.Default)

    private fun item(row: MessageRow): DueItem? {
        val it = open(row) ?: return null
        return DueItem(
            row.id, row.box, row.contactId, row.packageName, it.group, it.sender, it.text, it.key, row.time,
            row.due, it.allDay, row.remind, it.changed, it.told,
        )
    }

    override suspend fun drop(id: Long) {
        dao.drop(id)
        dao.sweepNotes()
    }

    override suspend fun remind(id: Long, at: Long) = dao.remind(id, at) > 0

    override suspend fun note(text: String, at: Long): Boolean {
        if (!crypto.available()) return false
        val words = text.trim().take(NOTE_LENGTH)
        if (words.isEmpty()) return false
        val now = clock()
        dao.insert(
            MessageRow(
                hash = crypto.fingerprint("$NOTE\u0000$now\u0000$at\u0000$words"), box = NOTE, contactId = null, packageName = "",
                time = now, read = true, data = seal(MessagePayload(null, "", words, "")), remind = at,
            ),
        )
        return true
    }

    override suspend fun reminded(id: Long) {
        dao.remind(id, null)
        dao.sweepNotes()
    }

    override suspend fun told(id: Long, at: Long) {
        val row = dao.row(id) ?: return
        dao.write(id, seal((open(row) ?: return).copy(told = at)))
    }

    private companion object {
        const val NOTE_LENGTH = 2000
    }
}
