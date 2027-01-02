package com.anuj.notifguard.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.FakeCrypto
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.WatchedCrypto
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.Tier
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DamageTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(Dispatchers.IO)
    private val key = ByteArray(32) { it.toByte() }
    private val database get() = context.getDatabasePath("guard.db")
    private val marker get() = File(context.noBackupFilesDir, "guard.db.marker")
    private val aside get() = File(context.noBackupFilesDir, "damaged")
    private val prefs get() = context.getSharedPreferences("guard_settings", Context.MODE_PRIVATE)

    private fun open(crypto: Crypto = FakeCrypto(key)) =
        RoomGuardRepository(context, crypto, scope).also { runBlocking { it.awaitReady() } }

    private fun setUp() = runBlocking {
        open().apply {
            saveContact(PRIYA)
            saveContact(RAHUL)
            updateSettings { it.copy(setupDone = true) }
            close()
        }
    }

    /** Whoever could still be read goes on being hidden or picked. */
    private fun assertDamaged(repository: RoomGuardRepository) {
        assertTrue(repository.damaged.value)
        assertEquals(repository.contacts.value.isEmpty(), repository.locked.value)
    }

    private fun assertWhole(repository: RoomGuardRepository) {
        assertFalse(repository.damaged.value)
        assertFalse(repository.locked.value)
    }

    private fun keptAside(name: String) = aside.walk().any { it.name == name }

    @Test
    fun `a first install and an app left empty are not damaged`() = runBlocking {
        val first = open()
        assertWhole(first)
        first.close()
        open().apply {
            assertWhole(this)
            val id = saveContact(RAHUL)
            deleteContact(id)
            close()
        }
        assertWhole(open())
        assertFalse(aside.exists())
    }

    @Test
    fun `an update from before the marker is not damage`() {
        setUp()
        marker.delete()
        val repository = open()
        assertWhole(repository)
        assertEquals(2, repository.contacts.value.size)
    }

    @Test
    fun `the marker holds no names`() {
        setUp()
        val text = marker.readText()
        assertFalse("Priya" in text)
        assertFalse("Rahul" in text)
    }

    @Test
    fun `a replaced key is damage, and what was there is kept aside`() {
        setUp()
        val repository = open(FakeCrypto())
        assertDamaged(repository)
        assertTrue(repository.contacts.value.isEmpty())
        assertTrue(keptAside("guard.db"))
    }

    @Test
    fun `a key replaced before the marker shows in rows that none open`() {
        setUp()
        marker.delete()
        assertDamaged(open(FakeCrypto()))
        assertTrue(keptAside("guard.db"))
    }

    @Test
    fun `a corrupt database is moved aside, not deleted`() {
        setUp()
        database.writeBytes(ByteArray(8192) { 7 })
        File(database.path + "-wal").delete()
        val repository = open()
        assertDamaged(repository)
        assertTrue(aside.walk().any { it.name == "guard.db" && it.readBytes().all { byte -> byte == 7.toByte() } })
        assertTrue(repository.settings.value.setupDone)
    }

    @Test
    fun `a database that is gone is damage`() {
        setUp()
        context.deleteDatabase("guard.db")
        assertDamaged(open())
    }

    @Test
    fun `one contact that can't be read is damage, and the rest stay`() {
        setUp()
        android.database.sqlite.SQLiteDatabase.openDatabase(database.path, null, 0).use {
            it.execSQL("UPDATE contacts SET data = x'010203' WHERE id = (SELECT MIN(id) FROM contacts)")
        }
        val repository = open()
        assertDamaged(repository)
        assertEquals(listOf(RAHUL.name), repository.contacts.value.map { it.name })
        assertTrue(keptAside("guard.db"))
    }

    @Test
    fun `settings that can't be read are damage`() {
        setUp()
        prefs.edit().putString("settings", "{half").commit()
        val repository = open()
        assertDamaged(repository)
        assertTrue(repository.settings.value.setupDone)
        assertEquals(2, repository.contacts.value.size)
        assertTrue(keptAside("guard_settings.xml"))
    }

    @Test
    fun `settings that are gone are damage`() {
        setUp()
        prefs.edit().clear().commit()
        assertDamaged(open())
    }

    @Test
    fun `it stays damaged over a restart until he starts over`() = runBlocking {
        setUp()
        open(FakeCrypto(ByteArray(32))).close()
        val again = open(FakeCrypto(ByteArray(32)))
        assertDamaged(again)
        again.clearDamaged()
        assertWhole(again)
        again.close()
        assertWhole(open(FakeCrypto(ByteArray(32))))
    }

    @Test
    fun `bringing a file back clears it`() = runBlocking {
        setUp()
        val repository = open(FakeCrypto())
        repository.bringBack(Backup(listOf(PRIYA), GuardSettings()))
        assertWhole(repository)
        assertEquals(listOf(PRIYA.name), repository.contacts.value.map { it.name })
    }

    private fun copied(daysAgo: Long) =
        File(aside, "${System.currentTimeMillis() - daysAgo * 24 * 60 * 60_000L}/guard.db").apply { parentFile!!.mkdirs(); writeText("x") }

    @Test
    fun `copies set aside go when he starts over or brings a file back`() = runBlocking {
        setUp()
        val repository = open(FakeCrypto())
        assertTrue(keptAside("guard.db"))
        repository.clearDamaged()
        assertFalse(aside.exists())
        copied(0)
        repository.bringBack(Backup(listOf(PRIYA), GuardSettings()))
        assertFalse(aside.exists())
    }

    @Test
    fun `copies set aside go after 30 days`() {
        val old = copied(31)
        val new = copied(29)
        open().close()
        assertFalse(old.exists())
        assertTrue(new.exists())
    }

    @Test
    fun `deleting or erasing somebody private drops the copies, and nothing else does`() = runBlocking {
        setUp()
        val repository = open()
        val (private, picked) = repository.contacts.value.sortedBy { it.tier != Tier.PRIVATE }.map { it.id }
        copied(0)
        repository.clear(Box.INBOX)
        repository.deleteContact(picked)
        assertTrue(aside.exists())
        repository.clear(Box.VAULT, private)
        assertFalse(aside.exists())
        copied(0)
        repository.deleteContact(private)
        assertFalse(aside.exists())
    }

    @Test
    fun `a key held back is locked, not damaged`() = runBlocking {
        setUp()
        val crypto = WatchedCrypto(key).apply { withheld = true }
        val repository = open(crypto)
        assertTrue(repository.locked.value)
        assertFalse(repository.damaged.value)
        crypto.withheld = false
        withTimeout(15_000) { repository.locked.first { !it } }
        assertFalse(repository.damaged.value)
    }
}
