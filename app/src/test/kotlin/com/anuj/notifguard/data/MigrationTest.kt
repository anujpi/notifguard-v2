package com.anuj.notifguard.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.FakeCrypto
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val crypto = FakeCrypto(ByteArray(32) { it.toByte() })

    /** A file as version [version] wrote it, built from the schema exported then. */
    private fun first(name: String, version: Int = 1, fill: (SQLiteDatabase) -> Unit) {
        val schema = Json.parseToJsonElement(File("schemas/com.anuj.notifguard.data.GuardDatabase/$version.json").readText())
            .jsonObject.getValue("database").jsonObject
        val file = context.getDatabasePath(name).apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            schema.getValue("entities").jsonArray.map { it.jsonObject }.forEach { entity ->
                val table = entity.getValue("tableName").jsonPrimitive.content
                fun sql(value: String) = db.execSQL(value.replace("\${TABLE_NAME}", table))
                sql(entity.getValue("createSql").jsonPrimitive.content)
                entity["indices"]?.jsonArray?.forEach { sql(it.jsonObject.getValue("createSql").jsonPrimitive.content) }
            }
            schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            fill(db)
            db.version = version
        }
    }

    @Test
    fun `a file from version 1 keeps everything and takes due dates`() = runBlocking {
        first("old.db") { db ->
            db.execSQL("INSERT INTO contacts (id, data) VALUES (7, ?)", arrayOf(crypto.encrypt(Json.encodeToString(Contact.serializer(), RAHUL))))
            db.execSQL(
                "INSERT INTO messages (id, hash, box, contactId, packageName, time, read, data) VALUES (1, 'h', 'INBOX', 7, 'com.whatsapp', 5, 0, ?)",
                arrayOf(crypto.encrypt("""{"group":null,"sender":"Rahul","text":"old words","key":"k"}""")),
            )
        }
        val repository = RoomGuardRepository(context, crypto, CoroutineScope(Dispatchers.IO), "old.db")
        repository.awaitReady()
        assertEquals(listOf(7L), repository.contacts.value.map { it.id })
        assertEquals(listOf("old words"), repository.messages(Box.INBOX).first().map { it.text })
        assertTrue(repository.dues.all().first().isEmpty())
        assertTrue(repository.dues.remind(1, System.currentTimeMillis() + 60_000))
        assertEquals(listOf("old words"), repository.dues.all().first().map { it.text })
        repository.close()
    }

    @Test
    fun `a file from version 2 keeps everything and takes habits`() = runBlocking {
        first("two.db", version = 2) { db ->
            db.execSQL("INSERT INTO contacts (id, data) VALUES (7, ?)", arrayOf(crypto.encrypt(Json.encodeToString(Contact.serializer(), RAHUL))))
            db.execSQL(
                "INSERT INTO messages (id, hash, box, contactId, packageName, time, read, data, due, remind) VALUES (1, 'h', 'INBOX', 7, 'com.whatsapp', 5, 0, ?, NULL, NULL)",
                arrayOf(crypto.encrypt("""{"group":null,"sender":"Rahul","text":"old words","key":"k"}""")),
            )
        }
        val repository = RoomGuardRepository(context, crypto, CoroutineScope(Dispatchers.IO), "two.db")
        repository.awaitReady()
        assertEquals(listOf(7L), repository.contacts.value.map { it.id })
        assertEquals(listOf("old words"), repository.messages(Box.INBOX).first().map { it.text })
        val neha = SeenSender(0, "com.whatsapp", "Neha", false, listOf(Handle("com.whatsapp", HandleType.NAME, "Neha")), 5)
        repository.habits.signal(neha, answered = false, mark = 5)
        assertEquals(listOf("Neha"), repository.habits.all().first().map { it.chat.displayName })
        repository.close()
    }
}
