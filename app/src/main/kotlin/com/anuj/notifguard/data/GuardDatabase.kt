package com.anuj.notifguard.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

// Anything that could name a person lives inside the encrypted `data` blob of its row.

@Entity(tableName = "contacts")
class ContactRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val data: ByteArray)

@Entity(tableName = "messages", indices = [Index("hash", unique = true), Index("box", "time")])
class MessageRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hash: String,
    val box: String,
    val contactId: Long?,
    val packageName: String,
    val time: Long,
    val read: Boolean,
    val data: ByteArray,
    /** When what it tells of is due; see [Dues]. */
    val due: Long? = null,
    /** When he asked to be reminded of it. */
    val remind: Long? = null,
)

@Entity(tableName = "seen", indices = [Index("fingerprint", unique = true)])
class SeenRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fingerprint: String,
    val lastSeen: Long,
    val data: ByteArray,
)

@Entity(tableName = "debug")
class DebugRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val time: Long, val data: ByteArray)

/** Android can't hand over a row much over 2 MB, and asking for one fails the whole read. Nothing kept is near this. */
internal const val ROW_MAX = 1_048_576
internal const val FITS = "length(data) <= $ROW_MAX"
private const val TOO_BIG = "length(data) > $ROW_MAX"

/** Still to come: trimming and clearing leave it. */
private const val NOT_COMING = "remind IS NULL AND (due IS NULL OR due <= CAST(strftime('%s', 'now') AS INTEGER) * 1000)"

/** How many messages a box holds from one app. */
class Held(val packageName: String, val count: Int)

@Dao
interface GuardDao {
    @Query("SELECT * FROM contacts ORDER BY id")
    suspend fun contacts(): List<ContactRow>

    @Upsert
    suspend fun upsertContact(row: ContactRow): Long

    @Query("DELETE FROM contacts WHERE id = :id")
    suspend fun deleteContact(id: Long)

    /** What was hidden of somebody who no longer is. */
    @Query("UPDATE messages SET box = 'INBOX' WHERE box = 'VAULT' AND contactId = :contactId")
    suspend fun releaseVault(contactId: Long)

    @Query("DELETE FROM messages WHERE box = 'VAULT' AND contactId = :contactId")
    suspend fun eraseVault(contactId: Long)

    /** Hidden under somebody who is gone, where nobody can see or erase it. */
    @Query("DELETE FROM messages WHERE box = 'VAULT' AND contactId NOT IN (SELECT id FROM contacts)")
    suspend fun eraseOrphanVault()

    @Query("SELECT * FROM messages WHERE box = :box AND $FITS ORDER BY time DESC, id DESC")
    fun messages(box: String): Flow<List<MessageRow>>

    /** The newest of each contact's, without reading the rest. */
    @Query("SELECT * FROM messages WHERE id IN (SELECT (SELECT id FROM messages WHERE box = :box AND contactId = c.contactId AND $FITS ORDER BY time DESC, id DESC LIMIT 1) FROM (SELECT DISTINCT contactId FROM messages WHERE box = :box AND contactId IS NOT NULL) c) ORDER BY time DESC, id DESC")
    fun latest(box: String): Flow<List<MessageRow>>

    @Query("SELECT COUNT(*) FROM messages WHERE box = :box AND read = 0 AND (contactId IS NULL OR contactId NOT IN (:except))")
    fun unread(box: String, except: Set<Long>): Flow<Int>

    @Query("SELECT * FROM messages WHERE box = :box AND packageName = :packageName AND time <= :until AND $FITS ORDER BY time DESC, id DESC LIMIT :limit")
    suspend fun recent(box: String, packageName: String, until: Long, limit: Int): List<MessageRow>

    @Query("SELECT DISTINCT packageName FROM messages WHERE box = :box")
    fun apps(box: String): Flow<List<String>>

    @Query("SELECT * FROM messages WHERE box != :box AND $FITS")
    suspend fun messagesOutside(box: String): List<MessageRow>

    @Query("SELECT COUNT(*) FROM messages WHERE box = :box AND read = 0")
    fun unread(box: String): Flow<Int>

    @Query("SELECT contactId, COUNT(*) AS count, MAX(time) AS newest FROM messages WHERE box = :box AND read = 0 AND contactId IS NOT NULL GROUP BY contactId ORDER BY contactId")
    fun unreadByContact(box: String): Flow<List<Unread>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessages(rows: List<MessageRow>)

    /** Under [contactId] as well: the vault shows only what is filed under somebody. */
    @Query("UPDATE messages SET box = :box, contactId = :contactId WHERE id IN (:ids)")
    suspend fun move(ids: List<Long>, box: String, contactId: Long)

    @Query("UPDATE messages SET read = 1 WHERE box = :box AND (:contactId IS NULL OR contactId = :contactId) AND (:packageName IS NULL OR packageName = :packageName)")
    suspend fun markRead(box: String, contactId: Long?, packageName: String?)

    @Query("UPDATE messages SET contactId = :into, box = :box WHERE contactId = :from")
    suspend fun hand(from: Long, into: Long, box: String)

    @Query("UPDATE messages SET read = 1 WHERE id IN (:ids)")
    suspend fun markRead(ids: List<Long>)

    @Query("SELECT * FROM messages WHERE contactId = :contactId AND packageName = :packageName AND time >= :from AND $FITS")
    suspend fun messagesSince(contactId: Long, packageName: String, from: Long): List<MessageRow>

    @Query("DELETE FROM messages WHERE id IN (:ids)")
    suspend fun deleteMessages(ids: List<Long>)

    @Query("DELETE FROM messages WHERE box = :box AND (:contactId IS NULL OR contactId = :contactId) AND $NOT_COMING")
    suspend fun clear(box: String, contactId: Long?)

    /** By when they came in here, not by the time they say they were sent: an app can write any. */
    @Query("SELECT packageName, COUNT(*) AS count FROM messages WHERE box = :box AND $NOT_COMING GROUP BY packageName")
    suspend fun held(box: String): List<Held>

    @Query("DELETE FROM messages WHERE id IN (SELECT id FROM messages WHERE box = :box AND packageName = :packageName AND $NOT_COMING ORDER BY id LIMIT :count)")
    suspend fun dropOldest(box: String, packageName: String, count: Int)

    /** Dates taken out of messages. What he asked to be reminded of himself always stays. */
    @Query("DELETE FROM messages WHERE box = :box AND packageName = :packageName AND due IS NOT NULL AND remind IS NULL AND id NOT IN (SELECT id FROM messages WHERE box = :box AND packageName = :packageName AND due IS NOT NULL AND remind IS NULL ORDER BY id DESC LIMIT :keep)")
    suspend fun trimDated(box: String, packageName: String, keep: Int)

    @Query("DELETE FROM messages WHERE box = 'VAULT' AND contactId = :contactId AND packageName = :packageName AND id NOT IN (SELECT id FROM messages WHERE box = 'VAULT' AND contactId = :contactId AND packageName = :packageName ORDER BY id DESC LIMIT :keep)")
    suspend fun trimPosed(contactId: Long, packageName: String, keep: Int)

    @Query("SELECT * FROM seen WHERE $FITS ORDER BY lastSeen DESC, id DESC")
    fun seen(): Flow<List<SeenRow>>

    @Query("SELECT * FROM seen WHERE $FITS")
    suspend fun allSeen(): List<SeenRow>

    @Query("SELECT * FROM seen WHERE fingerprint = :fingerprint AND $FITS")
    suspend fun seenBy(fingerprint: String): SeenRow?

    @Upsert
    suspend fun upsertSeen(row: SeenRow)

    @Query("DELETE FROM seen WHERE id IN (:ids)")
    suspend fun deleteSeen(ids: List<Long>)

    @Query("SELECT COUNT(*) FROM seen")
    suspend fun seenCount(): Int

    @Query("SELECT * FROM debug WHERE $FITS ORDER BY id DESC")
    fun debug(): Flow<List<DebugRow>>

    @Insert
    suspend fun insertDebug(row: DebugRow)

    @Query("DELETE FROM debug WHERE id NOT IN (SELECT id FROM debug ORDER BY id DESC LIMIT :keep)")
    suspend fun trimDebug(keep: Int)

    @Query("DELETE FROM debug")
    suspend fun clearDebug()

    @Query("DELETE FROM debug WHERE time < :before")
    suspend fun expireDebug(before: Long)

    @Query("DELETE FROM messages WHERE $TOO_BIG")
    suspend fun deleteHugeMessages()

    @Query("DELETE FROM seen WHERE $TOO_BIG")
    suspend fun deleteHugeSeen()

    @Query("DELETE FROM debug WHERE $TOO_BIG")
    suspend fun deleteHugeDebug()
}

@Database(
    entities = [ContactRow::class, MessageRow::class, SeenRow::class, DebugRow::class, HabitRow::class],
    version = 3,
    exportSchema = true,
)
abstract class GuardDatabase : RoomDatabase() {
    abstract fun dao(): GuardDao
    abstract fun due(): DueDao
    abstract fun habits(): HabitDao
}

val ONE_TO_TWO = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN due INTEGER")
        db.execSQL("ALTER TABLE messages ADD COLUMN remind INTEGER")
    }
}

val TWO_TO_THREE = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `habits` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `fingerprint` TEXT NOT NULL, " +
                "`lastSeen` INTEGER NOT NULL, `kept` INTEGER NOT NULL, `data` BLOB NOT NULL)",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_habits_fingerprint` ON `habits` (`fingerprint`)")
    }
}
