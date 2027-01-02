package com.anuj.notifguard.data

import com.anuj.notifguard.Demo
import com.anuj.notifguard.FakeRepository
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.core.PrivateReveal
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

    @Test fun `a file from before, with less work in it, still opens`() {
        assertEquals(600_000, BackupFormat.ITERATIONS)
        val old = BackupFormat.seal(Backup(people, settings), password, iterations = 210_000)
        assertEquals(people, BackupFormat.open(old, password).contacts)
        assertEquals(BackupFormat.DAMAGED, said(iterations(209_999)))
    }

    @Test fun `passwords anybody would try are known`() {
        listOf("aaaaaaaa", "        ", "20040117", "98765432101", "password", "PassWord", "12345678", "qwertyui")
            .forEach { assertTrue(it, BackupFormat.obvious(it)) }
        listOf("correct horse", "987654321012", "pass-word-9").forEach { assertFalse(it, BackupFormat.obvious(it)) }
    }

    @Test fun `due dates switched off stay off, and an older file has them on`() {
        val off = BackupFormat.seal(Backup(people, settings.copy(dueDates = false)), password)
        assertFalse(BackupFormat.open(off, password).settings.dueDates)
        assertTrue(kotlinx.serialization.json.Json.decodeFromString(Backup.serializer(), """{"contacts":[],"settings":{}}""").settings.dueDates)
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

    @Test fun `more people or links than anyone has refuses the whole file`() {
        fun seal(contacts: List<Contact>) = BackupFormat.seal(Backup(contacts, settings), password)
        fun links(n: Int) = Demo.rahul.copy(handles = List(n) { Handle(null, HandleType.NAME, "r$it") })
        assertEquals(1000, BackupFormat.open(seal(List(1000) { Demo.rahul }), password).contacts.size)
        assertEquals(BackupFormat.DAMAGED, said(seal(List(1001) { Demo.rahul })))
        assertEquals(1, BackupFormat.open(seal(listOf(links(2000))), password).contacts.size)
        assertEquals(BackupFormat.DAMAGED, said(seal(listOf(links(2001)))))
    }

    @Test fun `this phone keeps its debug log and what a private banner shows`() = runBlocking {
        val repository = FakeRepository()
        repository.settings.value = GuardSettings(privateReveal = PrivateReveal.ANIMATION_ONLY)
        repository.bringBack(Backup(emptyList(), settings.copy(debugLogging = true, privateReveal = PrivateReveal.SHOW_MESSAGE)))
        assertFalse(repository.settings.value.debugLogging)
        assertEquals(PrivateReveal.ANIMATION_ONLY, repository.settings.value.privateReveal)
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

    /** What must hold after a file meets somebody private: one private person under their id, with every link. */
    private fun bothWays(mine: Contact, filed: Contact) = runBlocking {
        val repository = FakeRepository()
        repository.saveContact(mine)
        repository.bringBack(Backup(listOf(filed), settings))
        repository.bringBack(Backup(listOf(filed), settings))
        val one = repository.contacts.value.single()
        assertEquals(Tier.PRIVATE, one.tier)
        assertEquals(mine.id, one.id)
        assertEquals((mine.handles + filed.handles).toSet(), one.handles.toSet())
    }

    private val insta = Handle(AppNames.INSTAGRAM, HandleType.USERNAME, "priya.n")
    private val instaId = Handle(AppNames.INSTAGRAM, HandleType.SHORTCUT_ID, "178414")
    private val other = Handle(AppNames.WHATSAPP, HandleType.NAME, "P")
    private val hidden = Demo.private.copy(handles = Demo.private.handles + insta)
    private val open = Demo.private.copy(id = 0, tier = Tier.PICKED)

    @Test fun `one more link here than in the file keeps them private`() = bothWays(hidden, open)

    @Test fun `an instagram id learned since keeps them private`() =
        bothWays(hidden.copy(handles = hidden.handles + instaId), open.copy(name = "priya.n", handles = listOf(insta)))

    @Test fun `the same name with no link in common keeps them private`() =
        bothWays(Demo.private, open.copy(name = " priya nair ", handles = listOf(other)))

    @Test fun `a private person in the file takes in the picked one here`() {
        bothWays(open.copy(id = 7), hidden.copy(id = 0))
        bothWays(open.copy(id = 7, name = "Pri"), hidden.copy(id = 0))
    }

    @Test fun `a private person here takes in every picked copy from either side`() = runBlocking {
        val repository = FakeRepository()
        repository.saveContact(hidden)
        repository.saveContact(open.copy(id = 7, name = "Pri", handles = listOf(insta)))
        repository.bringBack(Backup(listOf(hidden.copy(id = 0)), settings))
        assertEquals(listOf(4L), repository.contacts.value.map { it.id })
    }

    @Test fun `two in the file that are the same private person merge in turn`() = runBlocking {
        val repository = FakeRepository()
        repository.saveContact(hidden)
        val byLink = open.copy(name = "Pri", handles = listOf(insta, instaId))
        repository.bringBack(Backup(listOf(byLink, open.copy(handles = listOf(other))), settings))
        val one = repository.contacts.value.single()
        assertEquals(Tier.PRIVATE, one.tier)
        assertEquals((hidden.handles + instaId + other).toSet(), one.handles.toSet())
    }

    @Test fun `a picked namesake he already has stays his own`() = runBlocking {
        val repository = FakeRepository()
        val namesake = open.copy(id = 7, handles = listOf(other))
        repository.saveContact(Demo.private)
        repository.saveContact(namesake)
        repository.bringBack(Backup(listOf(Demo.private.copy(id = 0), namesake.copy(id = 0)), settings))
        assertEquals(mapOf(4L to Tier.PRIVATE, 7L to Tier.PICKED), repository.contacts.value.associate { it.id to it.tier })
        assertEquals(listOf(other), repository.contacts.value.single { it.id == 7L }.handles)
    }

    @Test fun `a picked namesake the file doesn't know is kept apart, and hidden`() = runBlocking {
        val repository = FakeRepository()
        repository.saveContact(open.copy(id = 7, handles = listOf(other)))
        repository.bringBack(Backup(listOf(Demo.private.copy(id = 0)), settings))
        assertEquals(2, repository.contacts.value.size)
        assertTrue(repository.contacts.value.all { it.tier == Tier.PRIVATE })
        assertEquals(listOf(other), repository.contacts.value.single { it.id == 7L }.handles)
    }

    @Test fun `two of one name in the file stay two, whichever comes first`() = runBlocking {
        val two = listOf(Demo.private.copy(id = 0), open.copy(handles = listOf(other)))
        listOf(two, two.reversed()).forEach { filed ->
            val repository = FakeRepository()
            repeat(2) { repository.bringBack(Backup(filed, settings)) }
            assertEquals(setOf(Tier.PRIVATE to Demo.private.handles, Tier.PICKED to listOf(other)), repository.contacts.value.map { it.tier to it.handles }.toSet())
            assertEquals(2, repository.contacts.value.size)
        }
    }

    @Test fun `a file with them switched off does not stop hiding them`() = runBlocking {
        val repository = FakeRepository()
        repository.saveContact(hidden)
        repository.bringBack(Backup(listOf(open.copy(enabled = false)), settings))
        assertTrue(repository.contacts.value.single().enabled)
    }

    @Test fun `a bank is not brought back, and he hears how many`() {
        fun sms(name: String, tier: Tier = Tier.PICKED) = Contact(name = name, tier = tier, handles = listOf(Handle(AppNames.GOOGLE_MESSAGES, HandleType.NAME, name)))
        val friend = Demo.rahul.copy(id = 0, handles = Demo.rahul.handles + Handle(AppNames.GOOGLE_MESSAGES, HandleType.NAME, "VM-HDFCBK"))
        val from = Backup(listOf(sms("VM-HDFCBK"), Contact(name = "HDFC Bank"), friend, sms("143", Tier.PRIVATE)), GuardSettings(allowedPackages = setOf("com.phonepe.app", "in.swiggy.android")))
        val repo = FakeRepository()
        assertEquals(2, runBlocking { repo.bringBack(from) })
        assertEquals(listOf(friend.name, "143"), repo.contacts.value.map { it.name })
        assertFalse(repo.contacts.value.first().handles.any { it.value == "VM-HDFCBK" })
        assertEquals(setOf("in.swiggy.android"), repo.settings.value.allowedPackages)

        // Picked by himself on this phone: that stands.
        val his = FakeRepository()
        runBlocking { his.saveContact(sms("VM-HDFCBK")) }
        assertEquals(0, runBlocking { his.bringBack(Backup(listOf(sms("VM-HDFCBK")), GuardSettings())) })
        assertEquals(1, his.contacts.value.size)
    }

    @Test fun `a file can't hold more words, times or apps than anybody would`() {
        val many = (1..50_000).map { "word$it" }
        val big = settings.copy(words = many, answers = many, allowedPackages = many.toSet(), notThem = many.toSet())
        val back = BackupFormat.open(BackupFormat.seal(Backup(listOf(Demo.rahul.copy(name = "n".repeat(1_000_000))), big), password), password)
        assertTrue(back.settings.words.size <= 200 && back.settings.answers.size <= 200)
        assertTrue(back.settings.allowedPackages.size <= 2000 && back.settings.notThem.size <= 2000)
        assertTrue(back.contacts.single().name.length <= 500)
    }
}
