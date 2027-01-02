package com.anuj.notifguard.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Habit
import com.anuj.notifguard.core.HabitDay
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.TextCleaner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A chat he hasn't picked and how often he opens or answers it. The id is the row's, not that of a [SeenSender]. */
data class ChatHabit(val chat: SeenSender, val days: List<HabitDay>, val hiddenUntil: Long = 0, val notNows: Int = 0)

/** What [Habit] suggests from. Never anything of a private person's, and nothing while contacts can't be read. */
interface Habits {
    fun all(): Flow<List<ChatHabit>>

    /** [chat] was opened or answered. [mark] is when the newest message of that was sent: one counts only once. */
    suspend fun signal(chat: SeenSender, answered: Boolean, mark: Long)

    suspend fun notNow(id: Long)
}

object NoHabits : Habits {
    override fun all(): Flow<List<ChatHabit>> = flowOf(emptyList())
    override suspend fun signal(chat: SeenSender, answered: Boolean, mark: Long) = Unit
    override suspend fun notNow(id: Long) = Unit
}

/** [kept]: he said "Not now", which must outlast the counting. */
@Entity(tableName = "habits", indices = [Index("fingerprint", unique = true)])
class HabitRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fingerprint: String,
    val lastSeen: Long,
    val kept: Boolean,
    val data: ByteArray,
)

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits ORDER BY lastSeen DESC, id DESC")
    fun rows(): Flow<List<HabitRow>>

    @Query("SELECT * FROM habits")
    suspend fun allRows(): List<HabitRow>

    @Query("SELECT * FROM habits WHERE fingerprint = :fingerprint")
    suspend fun by(fingerprint: String): HabitRow?

    @Query("SELECT * FROM habits WHERE id = :id")
    suspend fun row(id: Long): HabitRow?

    @Upsert
    suspend fun upsert(row: HabitRow)

    @Query("DELETE FROM habits WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>)

    @Query("DELETE FROM habits WHERE kept = 0 AND lastSeen < :before")
    suspend fun expire(before: Long)

    @Query("DELETE FROM habits WHERE id NOT IN (SELECT id FROM habits ORDER BY kept DESC, lastSeen DESC, id DESC LIMIT :keep)")
    suspend fun trim(keep: Int)

    @Query("DELETE FROM habits")
    suspend fun clear()
}

@Serializable
private class HabitPayload(
    val packageName: String,
    val name: String,
    val isGroup: Boolean,
    val handles: List<Handle>,
    val days: List<HabitDay> = emptyList(),
    val mark: Long = 0,
    val hiddenUntil: Long = 0,
    val notNows: Int = 0,
)

/** [writing] is the repository's, so that nothing is recorded of somebody while they are being made private. */
internal class RoomHabits(
    private val dao: HabitDao,
    private val crypto: Crypto,
    private val writing: Mutex,
    private val ready: suspend () -> Unit,
    private val readable: () -> Boolean,
    private val contacts: StateFlow<List<Contact>>,
    private val changed: Flow<*>,
    /** Whether the chat is this contact's, or shows them. */
    private val theirs: (Contact, SeenSender) -> Boolean,
    private val clock: () -> Long,
) : Habits {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private fun seal(value: HabitPayload) = crypto.encrypt(json.encodeToString(HabitPayload.serializer(), value))

    private fun open(data: ByteArray): HabitPayload? =
        crypto.decrypt(data)?.let { runCatching { json.decodeFromString(HabitPayload.serializer(), it) }.getOrNull() }

    private fun HabitPayload.chat(id: Long, lastSeen: Long) = SeenSender(id, packageName, name, isGroup, handles, lastSeen)

    override fun all(): Flow<List<ChatHabit>> = combine(dao.rows(), contacts, changed) { rows, _, _ ->
        // Before the contacts are loaded nobody would count as private.
        ready()
        if (!readable()) return@combine emptyList()
        val people = contacts.value
        rows.mapNotNull { row ->
            val stored = open(row.data) ?: return@mapNotNull null
            val chat = stored.chat(row.id, row.lastSeen)
            if (people.any { theirs(it, chat) }) return@mapNotNull null
            ChatHabit(chat, stored.days, stored.hiddenUntil, stored.notNows)
        }
    }.flowOn(Dispatchers.Default)

    override suspend fun signal(chat: SeenSender, answered: Boolean, mark: Long) {
        ready()
        writing.withLock {
            if (!readable() || contacts.value.any { theirs(it, chat) }) return
            val now = clock()
            val fingerprint = crypto.fingerprint("habit\u0000${chat.packageName}\u0000${chat.isGroup}\u0000${TextCleaner.key(chat.displayName)}")
            val old = dao.by(fingerprint)
            val before = old?.let { open(it.data) }
            if (before != null && mark <= before.mark) return
            val next = HabitPayload(
                chat.packageName, chat.displayName, chat.isGroup,
                (chat.handles + before?.handles.orEmpty()).distinct().sortedBy { it.type }.take(12),
                Habit.noted(before?.days.orEmpty(), Habit.day(now), answered), mark,
                before?.hiddenUntil ?: 0, before?.notNows ?: 0,
            )
            dao.upsert(HabitRow(old?.id ?: 0, fingerprint, now, next.notNows > 0, seal(next)))
            tidy()
        }
    }

    override suspend fun notNow(id: Long) {
        ready()
        writing.withLock {
            if (!readable()) return
            val row = dao.row(id) ?: return
            val old = open(row.data) ?: return
            val next = HabitPayload(
                old.packageName, old.name, old.isGroup, old.handles, old.days, old.mark,
                clock() + Habit.HIDDEN_DAYS * Habit.DAY_MILLIS, old.notNows + 1,
            )
            dao.upsert(HabitRow(row.id, row.fingerprint, row.lastSeen, true, seal(next)))
        }
    }

    /** Older than is kept, or more than are kept. The caller holds [writing]. */
    suspend fun tidy() {
        dao.expire(clock() - Habit.KEEP_DAYS * Habit.DAY_MILLIS)
        dao.trim(Habit.CHATS)
    }

    /** [contact] was picked or became private. The caller holds [writing]. */
    suspend fun forget(contact: Contact) = forget { theirs(contact, it) }

    /** Every chat [which] says. The caller holds [writing]. */
    suspend fun forget(which: (SeenSender) -> Boolean) {
        val gone = dao.allRows().filter { row -> open(row.data)?.let { which(it.chat(row.id, row.lastSeen)) } == true }
        gone.map { it.id }.chunked(500).forEach { dao.delete(it) }
    }

    suspend fun clear() = dao.clear()
}
