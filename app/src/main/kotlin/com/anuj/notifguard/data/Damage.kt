package com.anuj.notifguard.data

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import android.util.AtomicFile
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What was once saved, kept outside the database so that its loss shows. No names and no counts: a keyed hash
 * that tells one key from another, and a few yes or no.
 */
@Serializable
internal data class Marker(
    val key: String = "",
    val people: Boolean = false,
    val settings: Boolean = false,
    val setup: Boolean = false,
    /** Stays until he has brought back a file or started over. */
    val damaged: Boolean = false,
)

/** The marker, and the files as they are on disk. Damaged ones are only ever moved or copied aside. */
internal class Damage(private val context: Context, private val databaseName: String) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "$databaseName.marker"))
    private val copies = File(context.noBackupFilesDir, "damaged")
    private val aside by lazy { File(copies, "${System.currentTimeMillis()}") }

    /** Null on a first install, and after an update from before there was one. */
    var marker: Marker? = runCatching { Json.decodeFromString(Marker.serializer(), file.readFully().decodeToString()) }.getOrNull()
        private set

    @Synchronized
    fun mark(change: (Marker) -> Marker) {
        val next = change(marker ?: Marker())
        if (next == marker) return
        marker = next
        runCatching {
            val out = file.startWrite()
            try {
                out.write(Json.encodeToString(Marker.serializer(), next).toByteArray())
                file.finishWrite(out)
            } catch (e: Exception) {
                file.failWrite(out)
                throw e
            }
        }
    }

    /** The copies hold what was saved, as it was: once of no more use, or once somebody in them is to be forgotten. */
    fun dropCopies() {
        copies.deleteRecursively()
    }

    /** Each is kept under the time it was made. */
    fun dropOldCopies(now: Long) {
        copies.listFiles()?.filter { now - (it.name.toLongOrNull() ?: it.lastModified()) > COPIES_KEPT_MILLIS }
            ?.forEach { it.deleteRecursively() }
    }

    private fun databaseFiles(): List<File> {
        val path = context.getDatabasePath(databaseName).path
        return listOf("", "-wal", "-shm", "-journal").map { File(path + it) }.filter { it.exists() }
    }

    /** False if they could not be copied, and then nothing of them may be dropped. */
    fun keepSettings(name: String): Boolean {
        val saved = File(context.dataDir, "shared_prefs/$name.xml")
        return !saved.exists() || runCatching { saved.copyTo(File(aside, saved.name), overwrite = true) }.isSuccess
    }

    /** False if they could not all be copied, and then nothing of them may be cleared. */
    fun copyDatabase(): Boolean = runCatching { databaseFiles().forEach { it.copyTo(File(aside, it.name), overwrite = true) } }.isSuccess

    fun moveDatabase() {
        aside.mkdirs()
        databaseFiles().forEach { it.renameTo(File(aside, it.name)) }
    }

    /** The default handler would delete the file, so this one leaves it alone. */
    private fun <T> read(block: (SQLiteDatabase) -> T): T {
        val path = context.getDatabasePath(databaseName).path
        val database = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READWRITE, DatabaseErrorHandler {})
        return try {
            block(database)
        } finally {
            database.close()
        }
    }

    /** To be asked before Room opens it. A failure for any other reason says nothing. */
    fun corrupt(): Boolean = context.getDatabasePath(databaseName).exists() && try {
        read { db -> db.rawQuery("PRAGMA quick_check(1)", null).use { !it.moveToFirst() || it.getString(0) != "ok" } }
    } catch (e: SQLiteDatabaseCorruptException) {
        true
    } catch (e: SQLiteException) {
        false
    }

    /** Every saved contact, still sealed; null when that can't be told just now. */
    fun contactRows(): List<Pair<Long, ByteArray>>? {
        if (!context.getDatabasePath(databaseName).exists()) return emptyList()
        return try {
            read { db ->
                db.rawQuery("SELECT id, data FROM contacts", null).use { rows ->
                    buildList { while (rows.moveToNext()) add(rows.getLong(0) to rows.getBlob(1)) }
                }
            }
        } catch (e: SQLiteException) {
            emptyList<Pair<Long, ByteArray>>().takeIf { "no such table" in e.message.orEmpty() }
        }
    }
}

private const val COPIES_KEPT_MILLIS = 30 * 24 * 60 * 60_000L

/** Room's own way with a corrupt database is to delete it. This one only says so. */
internal class KeepCorrupt(private val found: () -> Unit) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val room = configuration.callback
        val callback = object : SupportSQLiteOpenHelper.Callback(room.version) {
            override fun onConfigure(db: SupportSQLiteDatabase) = room.onConfigure(db)
            override fun onCreate(db: SupportSQLiteDatabase) = room.onCreate(db)
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onUpgrade(db, oldVersion, newVersion)
            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onDowngrade(db, oldVersion, newVersion)
            override fun onOpen(db: SupportSQLiteDatabase) = room.onOpen(db)
            override fun onCorruption(db: SupportSQLiteDatabase) = found()
        }
        return FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
                .name(configuration.name)
                .noBackupDirectory(configuration.useNoBackupDirectory)
                .callback(callback)
                .build(),
        )
    }
}
