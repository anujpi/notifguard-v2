package com.anuj.notifguard.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.FakeCrypto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A row too big for Android to hand over must not take the screen that lists it down. */
@RunWith(RobolectricTestRunner::class)
class OversizedRowTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(Dispatchers.IO)
    private val key = ByteArray(32) { it.toByte() }

    private fun open() = RoomGuardRepository(context, FakeCrypto(key), scope).also { runBlocking { it.awaitReady() } }

    private fun message(text: String, time: Long) = StoredMessage(0, Box.QUIET, null, "com.whatsapp", null, "A", text, time, false, "k")

    private fun database() = SQLiteDatabase.openDatabase(context.getDatabasePath("guard.db").path, null, SQLiteDatabase.OPEN_READWRITE)

    private fun poison() = database().use { db ->
        val huge = ByteArray(3_000_000)
        db.insertOrThrow(
            "messages", null,
            ContentValues().apply {
                put("hash", "huge"); put("box", "QUIET"); put("packageName", "com.whatsapp"); put("time", 5L); put("read", 0); put("data", huge)
                put("remind", Long.MAX_VALUE)
            },
        )
        db.insertOrThrow("seen", null, ContentValues().apply { put("fingerprint", "huge"); put("lastSeen", 5L); put("data", huge) })
        db.insertOrThrow("debug", null, ContentValues().apply { put("time", 5L); put("data", huge) })
    }

    private fun count(table: String) = database().use { db ->
        db.rawQuery("SELECT COUNT(*) FROM $table", null).use { it.moveToFirst(); it.getInt(0) }
    }

    @Test
    fun `an oversized row is skipped while it is there, and gone after a restart`() = runBlocking {
        val first = open()
        first.addMessages(listOf(message("fine", 1)))
        poison()
        assertEquals(listOf("fine"), first.messages(Box.QUIET).first().map { it.text })
        assertEquals(emptyList<String>(), first.latest(Box.QUIET).first().map { it.text })
        assertEquals(listOf("fine"), first.recent(Box.QUIET, "com.whatsapp", 10, 5).map { it.text })
        assertEquals(0, first.dues.all().first().size)
        assertEquals(0, first.seenSenders().first().size)
        assertEquals(0, first.debugLog().first().size)
        first.close()
        val second = open()
        assertEquals(listOf("fine"), second.messages(Box.QUIET).first().map { it.text })
        second.close()
        assertEquals(1, count("messages"))
        assertEquals(0, count("seen"))
        assertEquals(0, count("debug"))
    }

    @Test
    fun `a notification key without end does not make a row too big`() = runBlocking {
        val repository = open()
        repository.addMessages(listOf(message("m", 1).copy(notificationKey = "k".repeat(3_000_000))))
        assertEquals(listOf("m"), repository.messages(Box.QUIET).first().map { it.text })
    }
}
