package com.anuj.notifguard.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.FakeCrypto
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Habit
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.Tier
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HabitsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val crypto = FakeCrypto(ByteArray(32) { it.toByte() })
    private val name = "habits-${UUID.randomUUID()}.db"
    private var now = 1_800_000_000_000L
    private val repository = RoomGuardRepository(context, crypto, CoroutineScope(Dispatchers.IO), name, clock = { now })
    private var mark = 0L

    @After fun close() = repository.close()

    private fun chat(who: String, group: Boolean = false) =
        SeenSender(0, AppNames.WHATSAPP, who, group, listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, who)), 0)

    private suspend fun open(who: String, answered: Boolean = false) = repository.habits.signal(chat(who), answered, ++mark)

    private suspend fun all() = repository.habits.all().first()
    private suspend fun names() = all().map { it.chat.displayName }.toSet()

    private fun stored(): List<String> = SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
        db.rawQuery("SELECT fingerprint, data FROM habits", null).use { rows ->
            buildList { while (rows.moveToNext()) add(rows.getString(0) + String(rows.getBlob(1), Charsets.ISO_8859_1)) }
        }
    }

    @Test fun `days and how often are counted, and the name is not in the clear`() = runBlocking {
        open("Neha")
        open("Neha", answered = true)
        now += Habit.DAY_MILLIS
        open("Neha")
        val days = all().single().days
        assertEquals(listOf(1, 1), days.map { it.opens })
        assertEquals(listOf(1, 0), days.map { it.answers })
        assertFalse(stored().single().contains("Neha"))
    }

    @Test fun `what is no newer than the last counted does not count`() = runBlocking {
        repository.habits.signal(chat("Neha"), false, 10)
        repository.habits.signal(chat("Neha"), false, 10)
        repository.habits.signal(chat("Neha"), true, 9)
        assertEquals(1, all().single().days.single().let { it.opens + it.answers })
    }

    @Test fun `thirty days are kept, and two hundred chats`() = runBlocking {
        open("Old")
        now += 31 * Habit.DAY_MILLIS
        open("Neha")
        assertEquals(setOf("Neha"), names())
        repeat(Habit.CHATS + 5) { now += 1; open("Chat $it") }
        assertEquals(Habit.CHATS, all().size)
        assertFalse("Neha" in names())
    }

    @Test fun `not now is remembered, and outlasts what was counted`() = runBlocking {
        open("Neha")
        repository.habits.notNow(all().single().chat.id)
        assertEquals(1, all().single().notNows)
        assertEquals(now + Habit.HIDDEN_DAYS * Habit.DAY_MILLIS, all().single().hiddenUntil)
        now += 40 * Habit.DAY_MILLIS
        open("Neha")
        assertEquals(1, all().single().days.size)
        repository.habits.notNow(all().single().chat.id)
        assertEquals(2, all().single().notNows)
    }

    @Test fun `nothing of a private person is recorded, and becoming private deletes it`() = runBlocking {
        open("Neha")
        open("Meera")
        repository.habits.signal(chat("Neha and Meera", group = true), false, ++mark)
        repository.saveContact(Contact(name = "Neha", tier = Tier.PRIVATE))
        assertEquals(setOf("Meera"), names())
        assertEquals(1, stored().size)
        open("Neha")
        assertEquals(1, stored().size)
        repository.saveContact(PRIYA)
        open("Priya")
        assertEquals(1, stored().size)
    }

    @Test fun `picking a chat deletes it, and it is not recorded again`() = runBlocking {
        open("Neha")
        open("Meera")
        repository.saveContact(Contact(name = "Neha", handles = chat("Neha").handles))
        assertEquals(1, stored().size)
        open("Neha")
        assertEquals(setOf("Meera"), names())
        assertEquals(1, stored().size)
    }

    @Test fun `clearing the log clears it`() = runBlocking {
        open("Neha")
        repository.clearDebugLog()
        assertTrue(stored().isEmpty())
    }
}
