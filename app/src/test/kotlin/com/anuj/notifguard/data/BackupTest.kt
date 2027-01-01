package com.anuj.notifguard.data

import com.anuj.notifguard.Demo
import com.anuj.notifguard.FakeRepository
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.core.Tier
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val password = "correct horse".toCharArray()
    private val people = listOf(Demo.rahul, Demo.college, Demo.private)
    private val settings = GuardSettings(othersMode = OthersMode.TUCK_AWAY, allowedPackages = setOf("in.swiggy.android"), setupDone = true)
    private val file = BackupFormat.seal(Backup(people, settings), password)

    private fun said(bytes: ByteArray, with: CharArray = password) =
        assertThrows(BadBackup::class.java) { BackupFormat.open(bytes, with) }.message

    private fun changed(at: Int) = file.copyOf().also { it[at] = (it[at] + 1).toByte() }

    private fun iterations(n: Int) = file.copyOf().also { ByteBuffer.wrap(it, 5, 4).putInt(n) }

    @Test fun `what is saved comes back`() {
        val back = BackupFormat.open(file, password)
        assertEquals(people, back.contacts)
        assertEquals(settings, back.settings)
        assertEquals(BackupFormat.ITERATIONS, ByteBuffer.wrap(file, 5, 4).int)
    }

    @Test fun `no name or chat can be read in the file`() {
        val text = file.toString(Charsets.ISO_8859_1)
        listOf("Rahul", "Priya", "College", "919812345210", "whatsapp", "contacts").forEach { assertFalse(it, it in text) }
    }

    @Test fun `two saves of the same people share nothing but the start`() {
        val other = BackupFormat.seal(Backup(people, settings), password)
        assertFalse(other.copyOfRange(9, 37).contentEquals(file.copyOfRange(9, 37)))
    }

    @Test fun `a wrong password opens nothing`() = assertEquals(BackupFormat.WRONG, said(file, "wrong horse".toCharArray()))

    @Test fun `a changed byte anywhere is noticed`() {
        // Iterations, salt, IV, and the sealed part.
        listOf(8, 12, 30, 40, file.size - 1).forEach { assertTrue("$it", said(changed(it)) in setOf(BackupFormat.WRONG, BackupFormat.DAMAGED)) }
        assertEquals(BackupFormat.NOT_OURS, said(changed(0)))
    }

    @Test fun `a cut off file is refused`() {
        assertEquals(BackupFormat.NOT_OURS, said(ByteArray(0)))
        assertEquals(BackupFormat.DAMAGED, said(file.copyOf(20)))
        assertEquals(BackupFormat.WRONG, said(file.copyOf(file.size - 5)))
    }

    @Test fun `a file asking for endless work is refused before doing any`() {
        assertEquals(BackupFormat.DAMAGED, said(iterations(Int.MAX_VALUE)))
        assertEquals(BackupFormat.DAMAGED, said(iterations(-1)))
        assertEquals(BackupFormat.DAMAGED, said(iterations(1)))
    }

    @Test fun `a newer format is refused by name`() =
        assertEquals(BackupFormat.NEWER, said(file.copyOf().also { it[4] = 2 }))

    @Test fun `a file too big is not read to the end`() {
        val huge = ByteArray(BackupFormat.MAX_BYTES + 1)
        assertEquals(BackupFormat.TOO_BIG, assertThrows(BadBackup::class.java) { ByteArrayInputStream(huge).readBackup() }.message)
        assertEquals(BackupFormat.TOO_BIG, said(huge))
        assertArrayEquals(file, ByteArrayInputStream(file).readBackup())
    }

    @Test fun `an impossible night hour refuses the whole file`() {
        val bad = BackupFormat.seal(Backup(listOf(Demo.rahul, Demo.aman.copy(nightFrom = 99)), settings), password)
        assertEquals(BackupFormat.DAMAGED, said(bad))
    }

    @Test fun `bringing back twice doubles nobody and leaves the others`() = runBlocking {
        val repository = FakeRepository()
        repository.saveContact(Demo.rahul.copy(id = 7, symbol = "x"))
        repository.saveContact(Demo.aman.copy(id = 9))
        val filed = Backup(people.map { it.copy(id = 0) }, settings)
        repository.bringBack(filed)
        repository.bringBack(filed)
        val all = repository.contacts.value
        assertEquals(setOf("Rahul", "Aman", "College Gang", Demo.PRIVATE_NAME), all.map { it.name }.toSet())
        assertEquals(4, all.size)
        assertEquals(4, all.map { it.id }.toSet().size)
        assertNull(all.single { it.id == 7L }.symbol)
    }

    @Test fun `ids in the file are not trusted`() = runBlocking {
        val repository = FakeRepository()
        repository.saveContact(Demo.aman.copy(id = 1))
        repository.bringBack(Backup(listOf(Demo.rahul.copy(id = 1)), settings))
        assertEquals(setOf("Aman", "Rahul"), repository.contacts.value.map { it.name }.toSet())
    }

    @Test fun `an old file does not put a private person back in the open`() = runBlocking {
        val repository = FakeRepository()
        repository.saveContact(Demo.private)
        repository.bringBack(Backup(listOf(Demo.private.copy(id = 0, tier = Tier.PICKED)), settings))
        assertEquals(Tier.PRIVATE, repository.contacts.value.single().tier)
    }

    @Test fun `this phone keeps how it stands, and old times do not matter`() = runBlocking {
        val repository = FakeRepository()
        repository.settings.value = GuardSettings(guardOn = false, guardBackAt = 5_000, setupDone = false, pulledOne = true)
        val filed = Backup(
            listOf(Demo.rahul.copy(enabled = false, backAt = 1_000, upUntil = 1_000), Demo.aman.copy(enabled = false, backAt = 9_000)),
            settings.copy(guardOn = true, pulledRest = true),
        )
        repository.bringBack(filed, now = 2_000)
        assertEquals(settings.copy(guardOn = false, guardBackAt = 5_000, setupDone = false, pulledOne = true, pulledRest = false), repository.settings.value)
        val (rahul, aman) = repository.contacts.value.sortedByDescending { it.name }
        assertTrue(rahul.enabled)
        assertNull(rahul.upUntil)
        assertEquals(9_000L, aman.backAt)
        assertFalse(aman.enabled)
    }
}
