package com.anuj.notifguard.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.FakeCrypto
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.WatchedCrypto
import com.anuj.notifguard.core.Tier
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeout
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.RawNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RepositoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(Dispatchers.IO)
    private val key = ByteArray(32) { it.toByte() }

    private fun open(crypto: Crypto = FakeCrypto(key)) =
        RoomGuardRepository(context, crypto, scope).also { runBlocking { it.awaitReady() } }

    private fun message(i: Int, box: Box) = StoredMessage(
        0, box, 1, "com.whatsapp", null, "A", "m$i", i.toLong(), false, "k",
    )

    @Test
    fun `contacts and settings survive a restart`() = runBlocking {
        val first = open()
        val id = first.saveContact(PRIYA)
        first.saveContact(RAHUL)
        first.saveContact(PRIYA.copy(id = id, symbol = "🌙"))
        first.updateSettings { it.copy(guardOn = false, allowedPackages = setOf("a")) }
        first.close()
        val second = open()
        assertEquals(2, second.contacts.value.size)
        assertEquals(PRIYA.copy(id = id, symbol = "🌙"), second.contacts.value.first())
        assertEquals(GuardSettings(guardOn = false, allowedPackages = setOf("a")), second.settings.value)
    }

    private fun rows(repository: GuardRepository, box: Box) = runBlocking { repository.messages(box).first().map { it.text } }

    @Test
    fun `somebody no longer private gets their vault back in the Inbox`() = runBlocking {
        val repository = open()
        val priya = repository.saveContact(PRIYA)
        val neha = repository.saveContact(PRIYA.copy(name = "Neha", handles = emptyList()))
        repository.addMessages(listOf(message(1, Box.VAULT).copy(contactId = priya), message(2, Box.VAULT).copy(contactId = neha)))
        repository.saveContact(repository.contacts.value.first { it.id == priya }.copy(tier = Tier.PICKED))
        assertEquals(listOf("m1"), rows(repository, Box.INBOX))
        assertEquals(listOf("m2"), rows(repository, Box.VAULT))
        assertTrue(repository.messages(Box.INBOX).first().all { it.contactId == priya })
    }

    @Test
    fun `deleting somebody takes their vault with them and nothing else`() = runBlocking {
        val repository = open()
        val priya = repository.saveContact(PRIYA)
        val neha = repository.saveContact(PRIYA.copy(name = "Neha", handles = emptyList()))
        repository.addMessages(
            listOf(
                message(1, Box.VAULT).copy(contactId = priya), message(2, Box.INBOX).copy(contactId = priya),
                message(3, Box.VAULT).copy(contactId = neha),
            ),
        )
        repository.deleteContact(priya)
        assertEquals(listOf("m3"), rows(repository, Box.VAULT))
        assertEquals(listOf("m2"), rows(repository, Box.INBOX))
    }

    /** Rows as an older version could leave them: under a private person, under one no longer, and under nobody. */
    private fun leftBehind(): List<Long> = runBlocking {
        val repository = open()
        val priya = repository.saveContact(PRIYA)
        val rahul = repository.saveContact(RAHUL)
        repository.addMessages(
            listOf(
                message(1, Box.VAULT).copy(contactId = priya), message(2, Box.VAULT).copy(contactId = rahul),
                message(3, Box.VAULT).copy(contactId = 99),
            ),
        )
        repository.close()
        listOf(priya, rahul)
    }

    @Test
    fun `at start what nobody can see in the vault is put right`() = runBlocking {
        val (priya, rahul) = leftBehind()
        val repository = open()
        assertEquals(listOf("m1"), rows(repository, Box.VAULT))
        assertEquals(listOf(rahul), repository.messages(Box.INBOX).first().map { it.contactId })
        assertEquals(listOf(priya), repository.messages(Box.VAULT).first().map { it.contactId })
    }

    @Test
    fun `nothing is swept while somebody can't be read`() = runBlocking {
        leftBehind()
        android.database.sqlite.SQLiteDatabase.openDatabase(context.getDatabasePath("guard.db").path, null, 0).use {
            it.execSQL("UPDATE contacts SET data = x'010203' WHERE id = (SELECT MIN(id) FROM contacts)")
        }
        // The start that finds it, and the one after.
        repeat(2) {
            val repository = open()
            assertEquals(listOf("m3", "m2", "m1"), rows(repository, Box.VAULT))
            repository.close()
        }
    }

    private fun raw(title: String) = RawNotification(key = title, packageName = "com.whatsapp", postTime = 1, title = title)

    @Test
    fun `switching the debug log off clears it`() = runBlocking {
        val repository = open()
        repository.updateSettings { it.copy(debugLogging = true) }
        repository.logRaw(raw("a"), "allowed")
        repository.updateSettings { it.copy(guardOn = false) }
        assertEquals(1, repository.debugLog().first().size)
        repository.updateSettings { it.copy(debugLogging = false) }
        assertTrue(repository.debugLog().first().isEmpty())
    }

    @Test
    fun `the debug log keeps a week`() = runBlocking {
        val day = 24 * 60 * 60_000L
        var now = 100 * day
        fun at() = RoomGuardRepository(context, FakeCrypto(key), scope, clock = { now }).also { runBlocking { it.awaitReady() } }
        val first = at()
        first.logRaw(raw("a"), "allowed")
        now += 6 * day
        first.logRaw(raw("b"), "allowed")
        assertEquals(2, first.debugLog().first().size)
        now += 2 * day
        assertEquals(listOf("b"), first.debugLog().first().map { it.raw.title })
        first.close()
        // A start takes it off the disk too.
        at().close()
        now = 100 * day
        assertEquals(listOf("b"), at().debugLog().first().map { it.raw.title })
    }

    private val prefs get() = context.getSharedPreferences("guard_settings", Context.MODE_PRIVATE)
    private fun inTheClear() = prefs.all.values.joinToString()

    @Test
    fun `words and quick answers are not in the clear`() = runBlocking {
        val first = open()
        first.updateSettings { it.copy(words = listOf("scholarship"), answers = listOf("see you at nine")) }
        assertTrue("scholarship" !in inTheClear() && "see you at nine" !in inTheClear())
        first.close()
        val again = open()
        assertEquals(listOf("scholarship"), again.settings.value.words)
        assertEquals(listOf("see you at nine"), again.settings.value.answers)
        again.updateSettings { it.copy(words = emptyList(), answers = emptyList()) }
        again.close()
        assertEquals(GuardSettings(words = emptyList(), answers = emptyList()), open().settings.value)
    }

    @Test
    fun `what an older version left in the clear is sealed once`() = runBlocking {
        prefs.edit().putString("settings", """{"words":["scholarship"],"answers":["see you at nine"]}""").commit()
        val repository = open()
        assertEquals(listOf("scholarship"), repository.settings.value.words)
        assertEquals(listOf("see you at nine"), repository.settings.value.answers)
        assertTrue("scholarship" !in inTheClear() && "see you at nine" !in inTheClear())
        repository.close()
        assertEquals(listOf("scholarship"), open().settings.value.words)
    }

    @Test
    fun `without the key they read as nothing and are not written over`() = runBlocking {
        open().apply {
            updateSettings { it.copy(words = listOf("scholarship"), answers = listOf("see you at nine")) }
            close()
        }
        val crypto = WatchedCrypto(key).apply { withheld = true }
        val locked = open(crypto)
        assertTrue(locked.settings.value.words.isEmpty() && locked.settings.value.answers.isEmpty())
        locked.updateSettings { it.copy(guardOn = false, words = listOf("other")) }
        locked.close()
        val back = open()
        assertEquals(listOf("scholarship"), back.settings.value.words)
        assertEquals(listOf("see you at nine"), back.settings.value.answers)
        assertEquals(false, back.settings.value.guardOn)
    }

    @Test
    fun `without the key what was never sealed is kept as it was`() = runBlocking {
        prefs.edit().putString("settings", """{"words":["scholarship"]}""").commit()
        val locked = open(WatchedCrypto(key).apply { withheld = true })
        locked.updateSettings { it.copy(guardOn = false) }
        locked.close()
        assertEquals(listOf("scholarship"), open().settings.value.words)
    }

    @Test
    fun `sealed under a key that is gone, they are damage and set aside`() = runBlocking {
        open().apply {
            updateSettings { it.copy(words = listOf("scholarship")) }
            close()
        }
        val other = open(FakeCrypto())
        assertTrue(other.damaged.value)
        assertTrue(other.settings.value.words.isEmpty())
        assertTrue(File(context.noBackupFilesDir, "damaged").walk().any { it.name == "guard_settings.xml" })
        other.updateSettings { it.copy(words = listOf("new")) }
        assertEquals(listOf("new"), other.settings.value.words)
    }

    @Test
    fun `a copy brought back under somebody private leaves its messages in their vault`() = runBlocking {
        val repository = open()
        val private = repository.saveContact(PRIYA)
        val copy = repository.saveContact(RAHUL)
        repository.addMessages(listOf(message(1, Box.INBOX).copy(contactId = copy), message(2, Box.QUIET).copy(contactId = copy), message(3, Box.VAULT).copy(contactId = private)))
        // The file knows them as one: the private one, with the copy's link.
        repository.bringBack(Backup(listOf(PRIYA.copy(handles = PRIYA.handles + RAHUL.handles)), repository.settings.value))
        assertEquals(listOf(private to Tier.PRIVATE), repository.contacts.value.map { it.id to it.tier })
        val kept = repository.messages(Box.VAULT).first()
        assertEquals(listOf("m3", "m2", "m1"), kept.map { it.text })
        assertTrue(kept.all { it.contactId == private })
        assertTrue(repository.messages(Box.INBOX).first().isEmpty() && repository.messages(Box.QUIET).first().isEmpty())
    }

    @Test
    fun `a namesake hidden by a file keeps their own messages`() = runBlocking {
        val repository = open()
        val namesake = repository.saveContact(RAHUL.copy(name = PRIYA.name))
        repository.addMessages(listOf(message(1, Box.INBOX).copy(contactId = namesake, senderName = PRIYA.name)))
        repository.bringBack(Backup(listOf(PRIYA), repository.settings.value))
        assertEquals(2, repository.contacts.value.count { it.tier == Tier.PRIVATE })
        assertEquals(listOf(namesake), repository.messages(Box.VAULT).first().map { it.contactId })
    }

    @Test
    fun `what somebody sent before they were private is in their vault after`() = runBlocking {
        val repository = open()
        val handle = PRIYA.handles.first { it.type == com.anuj.notifguard.core.HandleType.NAME }
        repository.addMessages(listOf(message(1, Box.QUIET).copy(contactId = null, packageName = handle.packageName!!, senderName = handle.value)))
        val id = repository.saveContact(PRIYA)
        assertEquals(listOf(id to "m1"), repository.messages(Box.VAULT).first().map { it.contactId to it.text })
        assertTrue(repository.messages(Box.QUIET).first().isEmpty())
    }

    @Test
    fun `a lost key skips rows instead of crashing`() = runBlocking {
        open().apply {
            saveContact(PRIYA)
            addMessages(listOf(message(1, Box.VAULT)))
            close()
        }
        val other = open(FakeCrypto())
        assertTrue(other.contacts.value.isEmpty())
        assertTrue(other.messages(Box.VAULT).first().isEmpty())
        assertNull(FakeCrypto().decrypt(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `a key that comes late still brings the contacts back`() = runBlocking {
        open().apply {
            saveContact(PRIYA)
            close()
        }
        var refusals = 3
        val late = open(AesCrypto { if (refusals-- > 0) null else key })
        assertEquals(listOf(PRIYA.name), late.contacts.value.map { it.name })
    }

    @Test
    fun `a save still lands when the screen that asked for it goes away`() = runBlocking {
        val repository = open()
        launch(start = CoroutineStart.UNDISPATCHED) { repository.saveContact(PRIYA) }.cancelAndJoin()
        assertEquals(listOf(PRIYA.name), repository.contacts.value.map { it.name })
    }

    @Test
    fun `messages dedupe, sort newest first, cap, mark read and clear`() = runBlocking {
        val repository = open()
        repository.addMessages((1..1005).map { message(it, Box.QUIET) })
        repository.addMessages(listOf(message(1005, Box.QUIET)))
        val quiet = repository.messages(Box.QUIET).first()
        assertEquals(RoomGuardRepository.QUIET_CAP, quiet.size)
        assertEquals("m1005", quiet.first().text)
        assertEquals("m6", quiet.last().text)
        assertEquals(1000, repository.unreadCount(Box.QUIET).first())
        repository.markRead(Box.QUIET, contactId = 2)
        assertEquals(1000, repository.unreadCount(Box.QUIET).first())
        repository.markRead(Box.QUIET)
        assertEquals(0, repository.unreadCount(Box.QUIET).first())
        repository.clear(Box.QUIET)
        assertTrue(repository.messages(Box.QUIET).first().isEmpty())
    }

    @Test
    fun `seen senders merge and the debug log is capped`() = runBlocking {
        val repository = open()
        val sender = SeenSender(0, "com.whatsapp", "Aman", false, emptyList(), 1)
        repository.recordSeen(sender)
        repository.recordSeen(sender.copy(displayName = "aman", lastSeen = 2))
        assertEquals(1, repository.seenSenders().first().size)
        repeat(205) { repository.logRaw(RawNotification("k$it", "p"), "r") }
        val log = repository.debugLog().first()
        assertEquals(200, log.size)
        assertEquals("k204", log.first().raw.key)
        repository.clearDebugLog()
        assertTrue(repository.debugLog().first().isEmpty())
    }

    @Test
    fun `clearing one person leaves the others`() = runBlocking {
        val repository = open()
        repository.addMessages(listOf(message(1, Box.VAULT), message(2, Box.VAULT).copy(contactId = 2), message(3, Box.VAULT)))
        // Erased means all of it, also what he wanted to be reminded of.
        repository.dues.remind(repository.messages(Box.VAULT).first().first { it.text == "m3" }.id, System.currentTimeMillis() + 60_000)
        repository.clear(Box.VAULT, 1)
        assertEquals(listOf(2L), repository.messages(Box.VAULT).first().map { it.contactId })
    }

    @Test
    fun `a key that is held back locks the store, and nothing is lost or crashes`() = runBlocking {
        val crypto = WatchedCrypto(key)
        open(crypto).apply {
            saveContact(RAHUL)
            addMessages(listOf(message(1, Box.INBOX)))
            close()
        }
        crypto.withheld = true
        val repository = open(crypto)
        assertTrue(repository.locked.value)
        assertTrue(repository.contacts.value.isEmpty())
        assertEquals(0L, repository.saveContact(PRIYA))
        // Bringing people back from a file says so too, and leaves the settings.
        val settings = repository.settings.value
        assertTrue(runCatching { repository.bringBack(Backup(listOf(PRIYA), settings.copy(bannersOn = false))) }.isFailure)
        assertEquals(settings, repository.settings.value)
        val seen = MutableStateFlow<List<StoredMessage>?>(null)
        val reading = launch(Dispatchers.Default) { repository.messages(Box.INBOX).collect { seen.value = it } }
        assertTrue(withTimeout(5_000) { seen.first { it != null } }!!.isEmpty())

        crypto.withheld = false
        withTimeout(15_000) { repository.locked.first { !it } }
        assertEquals(listOf(RAHUL.name), repository.contacts.value.map { it.name })
        // With nothing new in the table.
        assertEquals("m1", withTimeout(5_000) { seen.first { !it.isNullOrEmpty() } }!!.single().text)
        reading.cancelAndJoin()
    }

    @Test
    fun `one new message decrypts one row`() = runBlocking {
        val crypto = WatchedCrypto(key)
        val repository = open(crypto)
        repository.addMessages((1..50).map { message(it, Box.INBOX) })
        val seen = MutableStateFlow(0)
        val reading = launch(Dispatchers.Default) { repository.messages(Box.INBOX).collect { seen.value = it.size } }
        withTimeout(5_000) { seen.first { it == 50 } }
        crypto.opened.set(0)
        repository.addMessages(listOf(message(51, Box.INBOX)))
        withTimeout(5_000) { seen.first { it == 51 } }
        assertEquals(1, crypto.opened.get())
        // A second reader of the same box opens nothing.
        assertEquals(51, repository.messages(Box.INBOX).first().size)
        assertEquals(1, crypto.opened.get())
        reading.cancelAndJoin()
    }

    @Test
    fun `nothing decrypted is kept once nobody reads the box`() = runBlocking {
        val crypto = WatchedCrypto(key)
        val repository = open(crypto)
        repository.addMessages((1..5).map { message(it, Box.VAULT) })
        repository.messages(Box.VAULT).first()
        crypto.opened.set(0)
        repository.messages(Box.VAULT).first()
        assertEquals(5, crypto.opened.get())
    }

    @Test
    fun `what is moved to the vault leaves the inbox that is being read`() = runBlocking {
        val repository = open()
        repository.addMessages(listOf(message(1, Box.INBOX).copy(contactId = null, senderName = "Priya"), message(2, Box.INBOX).copy(contactId = null)))
        val seen = MutableStateFlow<List<String>>(emptyList())
        val reading = launch(Dispatchers.Default) { repository.messages(Box.INBOX).collect { all -> seen.value = all.map { it.text } } }
        withTimeout(5_000) { seen.first { it.size == 2 } }
        repository.saveContact(PRIYA)
        withTimeout(5_000) { seen.first { it == listOf("m2") } }
        assertEquals(listOf("m1"), repository.messages(Box.VAULT).first().map { it.text })
        reading.cancelAndJoin()
    }

    @Test
    fun `unread is counted by contact without opening anything`() = runBlocking {
        val crypto = WatchedCrypto(key)
        val repository = open(crypto)
        repository.addMessages(
            listOf(
                message(1, Box.VAULT), message(2, Box.VAULT), message(3, Box.VAULT).copy(contactId = 2),
                message(4, Box.VAULT).copy(read = true), message(5, Box.INBOX), message(6, Box.VAULT).copy(contactId = null),
            ),
        )
        crypto.opened.set(0)
        assertEquals(listOf(Unread(1, 2, 2), Unread(2, 1, 3)), repository.unreadByContact(Box.VAULT).first())
        assertEquals(0, crypto.opened.get())
    }

    @Test
    fun `making someone private deletes the shared copies of the debug log`() = runBlocking {
        val repository = open()
        val id = repository.saveContact(PRIYA.copy(tier = Tier.PICKED))
        val shared = File(context.cacheDir, "debug/raku-samples.json")
        shared.parentFile!!.mkdirs()
        shared.writeText("[]")
        repository.saveContact(PRIYA.copy(id = id, tier = Tier.PICKED, symbol = "🌙"))
        assertTrue(shared.exists())
        repository.saveContact(PRIYA.copy(id = id))
        assertTrue(!shared.exists())
    }

    @Test
    fun `switched off and then made private, they are hidden`() = runBlocking {
        val repository = open()
        val id = repository.saveContact(RAHUL)
        repository.saveContact(repository.contacts.value.single().switched(false, backAt = 99))
        repository.saveContact(repository.contacts.value.single().copy(tier = Tier.PRIVATE))
        val now = repository.contacts.value.single()
        assertTrue(now.enabled)
        assertNull(now.backAt)
        // Switched off on purpose afterwards, it stays off.
        repository.saveContact(now.copy(enabled = false))
        assertTrue(!repository.contacts.value.single { it.id == id }.enabled)
    }

    @Test
    fun `the newest of each, the count and the apps are read without opening the rest`() = runBlocking {
        val crypto = WatchedCrypto(key)
        val repository = open(crypto)
        repository.addMessages((1..30).map { message(it, Box.INBOX).copy(contactId = (it % 3 + 1).toLong()) })
        repository.addMessages((31..40).map { message(it, Box.QUIET).copy(contactId = null, packageName = "p${it % 2}") })
        repository.addMessages(listOf(message(41, Box.QUIET).copy(contactId = 9)))
        crypto.opened.set(0)
        assertEquals(listOf("m30", "m29", "m28"), repository.latest(Box.INBOX).first().map { it.text })
        assertEquals(3, crypto.opened.get())
        assertEquals(10, repository.unreadCount(Box.QUIET, setOf(9L)).first())
        assertEquals(11, repository.unreadCount(Box.QUIET, emptySet()).first())
        assertEquals(setOf("p0", "p1", "com.whatsapp"), repository.apps(Box.QUIET).first().toSet())
        assertEquals(3, crypto.opened.get())
    }
}
