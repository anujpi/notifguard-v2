package com.anuj.notifguard.data

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.room.withTransaction
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.Expect
import com.anuj.notifguard.core.Pseudonyms
import com.anuj.notifguard.core.Sample
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.NeverKeep
import com.anuj.notifguard.core.NeverRead
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.TextCleaner
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.UNSURE
import com.anuj.notifguard.core.WORDLESS
import com.anuj.notifguard.core.privateIn
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** The last four go with [MessageRow.due]. */
@Serializable
internal data class MessagePayload(
    val group: String?,
    val sender: String,
    val text: String,
    val key: String,
    val mine: Boolean = false,
    val allDay: Boolean = false,
    val topic: String? = null,
    val changed: Boolean = false,
    /** When it was last reminded of. */
    val told: Long = 0,
)

@Serializable
private class SeenPayload(val packageName: String, val name: String, val isGroup: Boolean, val handles: List<Handle>)

@Serializable
private class DebugPayload(val raw: RawNotification, val reason: String, val sample: Sample? = null)

/** What he typed into the settings. Sealed, unlike the rest of them. */
@Serializable
private class Typed(val words: List<String>, val answers: List<String>)

private val json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

class RoomGuardRepository(
    context: Context,
    private val crypto: Crypto,
    scope: CoroutineScope,
    databaseName: String = "guard.db",
    private val clock: () -> Long = System::currentTimeMillis,
) : GuardRepository {
    /** Where the debug log's shared copies are written. */
    private val exports = File(context.applicationContext.cacheDir, "debug")
    private val damage = Damage(context.applicationContext, databaseName)
    private val db = Room.databaseBuilder(context.applicationContext, GuardDatabase::class.java, databaseName)
        .openHelperFactory(KeepCorrupt(::flag))
        .addMigrations(ONE_TO_TWO, TWO_TO_THREE)
        .build()
    private val dao = db.dao()
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val ready = CompletableDeferred<Unit>()
    private val writing = Mutex()

    private val contactState = MutableStateFlow<List<Contact>>(emptyList())
    private val savedSettings = prefs.getString(SETTINGS, null)
    private val readSettings = savedSettings?.let { decode(GuardSettings.serializer(), it) }
    /** Saved once and now gone or unreadable. */
    private val settingsLost = readSettings == null && (savedSettings != null || damage.marker?.settings == true)
    /** Whether the words and quick answers in [settings] are the saved ones, and may be written back. */
    private var typedRead = false
    private val settingsState = MutableStateFlow(
        // Setup is not asked for again: the note on Home comes first.
        (readSettings ?: GuardSettings(setupDone = settingsLost && damage.marker?.setup != false))
            // Until the key opens them they are as empty as everyone else.
            .let { if (prefs.contains(TYPED)) it.copy(words = emptyList(), answers = emptyList()) else it },
    )
    private val keyMissing = MutableStateFlow(false)
    private val damagedState = MutableStateFlow(damage.marker?.damaged == true)
    private val lockedState = MutableStateFlow(damagedState.value)
    private val openedRows = Box.entries.associateWith { OpenedRows<MessagePayload>() }
    override val contacts: StateFlow<List<Contact>> = contactState
    override val locked: StateFlow<Boolean> = lockedState
    override val damaged: StateFlow<Boolean> = damagedState
    override val settings: StateFlow<GuardSettings> = settingsState
    private val roomDues = RoomDues(db.due(), crypto, lockedState, { contactState.value }, { settingsState.value })
    override val dues: Dues = roomDues
    private val roomHabits = RoomHabits(
        db.habits(), crypto, writing, ready::await, { !lockedState.value && !damagedState.value && crypto.available() },
        contactState, combine(lockedState, damagedState) { a, b -> a || b }, ::belongs, clock,
    )
    override val habits: Habits = roomHabits

    init {
        if (settingsLost) {
            damage.keepSettings(PREFS)
            flag()
            store(settingsState.value)
        }
        scope.launch(Dispatchers.IO) {
            try {
                damage.dropOldCopies(clock())
                if (damage.corrupt()) {
                    damage.moveDatabase()
                    flag()
                }
                // Without the key nobody loads, and private people would not be hidden. Wait a
                // little for it; after that let the app start, and keep trying behind it.
                var tries = 0
                while (!crypto.available()) {
                    if (++tries == KEY_TRIES) {
                        setKeyMissing(true)
                        ready.complete(Unit)
                    }
                    delay(if (tries < KEY_TRIES) 200 else 5_000)
                }
                writing.withLock {
                    dao.deleteHugeMessages()
                    dao.deleteHugeSeen()
                    dao.deleteHugeDebug()
                    val whole = inspect()
                    readTyped()
                    contactState.value = loadContacts()
                    noteSaved()
                    setKeyMissing(false)
                    roomHabits.tidy()
                    if (whole) sweepVault()
                    // Before anybody can write to it.
                    if (prefs.getBoolean(CLEANED, false)) expireLog() else dao.clearDebug()
                }
                // Taken before anybody is let in, so nothing new is written while the old is being cleared.
                writing.withLock {
                    ready.complete(Unit)
                    // A failure is tried again on the next start.
                    runCatching { forgetNeverKept() }
                }
            } finally {
                ready.complete(Unit)
            }
        }
    }

    override suspend fun awaitReady() = ready.await()

    /**
     * Once: takes out what older versions kept of codes, bank texts and senders who are never read. What is filed
     * under somebody he picked or made private is not looked at. The caller holds [writing].
     */
    private suspend fun forgetNeverKept() {
        fun able() = !lockedState.value && crypto.available()
        if (prefs.getBoolean(CLEANED, false) || !able()) return
        val people = contactState.value
        val rows = dao.messagesOutside(Box.VAULT.name)
            .filter { it.contactId == null && (it.box == Box.QUIET.name || it.box == Box.INBOX.name) }
        for (batch in rows.chunked(BATCH)) {
            val gone = batch.filter { row ->
                val message = open(MessagePayload.serializer(), row.data) ?: return@filter false
                NeverRead.holds(row.packageName, message.group ?: message.sender, people) ||
                    NeverKeep.holds(message.text, row.packageName, message.sender) ||
                    NeverKeep.holds("${message.sender}\n${message.text}", row.packageName)
            }
            if (gone.isNotEmpty()) dao.deleteMessages(gone.map { it.id })
        }
        val seen = dao.allSeen().filter { row ->
            open(SeenPayload.serializer(), row.data)?.let { NeverRead.holds(it.packageName, it.name, people) || NeverKeep.holds(it.name, it.packageName) } == true
        }
        seen.map { it.id }.chunked(BATCH).forEach { dao.deleteSeen(it) }
        roomHabits.forget { NeverRead.holds(it.packageName, it.displayName, people) || NeverKeep.holds(it.displayName, it.packageName) }
        exports.deleteRecursively()
        if (able()) prefs.edit().putBoolean(CLEANED, true).apply()
    }

    private fun setKeyMissing(missing: Boolean) {
        keyMissing.value = missing
        // Whoever can still be read stays hidden or picked. With nobody left it would only silence everyone.
        lockedState.value = missing || damagedState.value && contactState.value.isEmpty()
    }

    /** Something saved is lost. Held until [clearDamaged]. */
    private fun flag() {
        damage.mark { it.copy(damaged = true) }
        damagedState.value = true
        setKeyMissing(keyMissing.value)
    }

    /**
     * Finds people who were saved and can't be had back, and sets aside what is left of them. False if there were any.
     */
    private suspend fun inspect(): Boolean {
        val before = damage.marker
        val rows = damage.contactRows() ?: return true
        val bad = rows.filter { open(Contact.serializer(), it.second) == null }
        val newKey = before != null && before.key.isNotEmpty() && before.key != crypto.fingerprint(MARK)
        when {
            newKey && (before?.people == true || rows.isNotEmpty()) || rows.isNotEmpty() && bad.size == rows.size -> {
                if (damage.copyDatabase()) db.clearAllTables()
                flag()
            }
            bad.isNotEmpty() -> {
                if (damage.copyDatabase()) bad.forEach { dao.deleteContact(it.first) }
                // Before there was a marker, a row from a key long gone may have lain here unnoticed.
                if (before != null) flag()
            }
            rows.isEmpty() && before?.people == true -> flag()
        }
        return bad.isEmpty()
    }

    /**
     * Puts right what is left in the vault of somebody deleted or no longer private. Only when every contact can be
     * read: one that can't may be the very person it belongs to.
     */
    private suspend fun sweepVault() {
        if (damagedState.value) return
        db.withTransaction {
            val rows = dao.contacts()
            val people = rows.mapNotNull { row -> open(Contact.serializer(), row.data)?.copy(id = row.id) }
            if (people.size != rows.size) return@withTransaction
            dao.eraseOrphanVault()
            people.filter { it.tier != Tier.PRIVATE }.forEach { dao.releaseVault(it.id) }
        }
    }

    /** Only once what is there has been looked at, with the key at hand. */
    private fun noteSaved() {
        val settings = settingsState.value
        damage.mark {
            it.copy(
                key = crypto.fingerprint(MARK),
                people = contactState.value.isNotEmpty(),
                settings = prefs.contains(SETTINGS),
                setup = settings.setupDone,
            )
        }
    }

    override suspend fun clearDamaged(): Unit = withContext(NonCancellable) {
        awaitReady()
        writing.withLock {
            damage.mark { it.copy(damaged = false, people = contactState.value.isNotEmpty()) }
            // He has brought a file back or started over.
            damage.dropCopies()
            damagedState.value = false
            setKeyMissing(keyMissing.value)
        }
    }

    /** The first time it is on disk before the marker says it was saved. */
    private fun store(settings: GuardSettings) {
        val edit = prefs.edit()
        var plain = settings
        // Unread, what is sealed stays as it is. With nothing sealed yet, they are in the clear until the key is here.
        if (typedRead || prefs.contains(TYPED)) {
            val unset = GuardSettings()
            // With nothing typed there is nothing to seal, nor to miss should the key be lost.
            val none = settings.words == unset.words && settings.answers == unset.answers
            if (typedRead) if (none) edit.remove(TYPED) else edit.putString(TYPED, sealed(Typed(settings.words, settings.answers)))
            plain = settings.copy(words = unset.words, answers = unset.answers)
        }
        edit.putString(SETTINGS, json.encodeToString(GuardSettings.serializer(), plain))
        if (damage.marker?.settings == true) edit.apply() else edit.commit()
        damage.mark { it.copy(settings = true, setup = settings.setupDone) }
    }

    private fun sealed(typed: Typed) = Base64.encodeToString(seal(Typed.serializer(), typed), Base64.NO_WRAP)

    /** With the key at hand: opens what was typed, or seals what an earlier version left in the clear. */
    private fun readTyped() {
        val saved = prefs.getString(TYPED, null)
        val now = settingsState.value
        if (saved == null) {
            typedRead = true
            val unset = GuardSettings()
            if (now.words != unset.words || now.answers != unset.answers) store(now)
            return
        }
        val typed = runCatching { open(Typed.serializer(), Base64.decode(saved, Base64.NO_WRAP)) }.getOrNull()
        if (typed != null) {
            typedRead = true
            settingsState.value = now.copy(words = typed.words, answers = typed.answers)
        } else if (damage.keepSettings(PREFS)) {
            // Sealed under a key that is gone. Lost, like anything else from then, and he is told.
            typedRead = true
            val next = now.copy(words = emptyList(), answers = GuardSettings().answers)
            store(next)
            settingsState.value = next
            flag()
        }
    }

    fun close() = db.close()

    private fun <T> decode(serializer: KSerializer<T>, text: String): T? =
        runCatching { json.decodeFromString(serializer, text) }.getOrNull()

    private fun <T> seal(serializer: KSerializer<T>, value: T) =
        crypto.encrypt(json.encodeToString(serializer, value))

    private fun <T> open(serializer: KSerializer<T>, data: ByteArray): T? =
        crypto.decrypt(data)?.let { decode(serializer, it) }

    private suspend fun loadContacts() = dao.contacts().mapNotNull { row ->
        open(Contact.serializer(), row.data)?.copy(id = row.id)
    }

    // Off the main thread: hiding history decrypts every stored row.
    // Not cancellable: leaving the screen mid-save must not leave them saved but unknown, or unhidden.
    override suspend fun saveContact(contact: Contact): Long = withContext(Dispatchers.Default + NonCancellable) {
        awaitReady()
        writing.withLock {
            if (!crypto.available()) return@withContext 0L
            val before = contactState.value.firstOrNull { it.id == contact.id }
            // Switched off they weren't to be heard from; private, that would leave them in the open.
            val next = if (contact.tier == Tier.PRIVATE && before != null && before.tier != Tier.PRIVATE) contact.switched(true) else contact
            val row = ContactRow(next.id, seal(Contact.serializer(), next))
            val inserted = db.withTransaction {
                // No longer private, what was hidden of theirs would be left where nobody can see it.
                if (before?.tier == Tier.PRIVATE && next.tier != Tier.PRIVATE) dao.releaseVault(next.id)
                dao.upsertContact(row)
            }
            val id = if (next.id == 0L) inserted else next.id
            val saved = next.copy(id = id)
            contactState.value = loadContacts()
            noteSaved()
            setKeyMissing(false)
            // Picked, there is nothing to suggest; private, nothing of theirs may stay.
            roomHabits.forget(saved)
            if (saved.tier == Tier.PRIVATE) hideHistory(saved, newlyPrivate = before?.tier != Tier.PRIVATE)
            id
        }
    }

    override suspend fun deleteContact(id: Long): Unit = withContext(NonCancellable) {
        awaitReady()
        writing.withLock {
            // Ahead of the delete, so that stopping in between never reads as damage.
            if (contactState.value.all { it.id == id }) damage.mark { it.copy(people = false) }
            val private = contactState.value.any { it.id == id && it.tier == Tier.PRIVATE }
            db.withTransaction {
                dao.eraseVault(id)
                dao.deleteContact(id)
            }
            if (private) damage.dropCopies()
            contactState.value = loadContacts()
        }
    }

    override suspend fun tuck(id: Long): Unit = withContext(NonCancellable) {
        awaitReady()
        writing.withLock {
            dao.hand(id, id, Box.VAULT.name)
            db.due().forgetVault()
        }
    }

    override suspend fun fold(from: Long, into: Long): Unit = withContext(NonCancellable) {
        awaitReady()
        writing.withLock {
            check(from != into && contactState.value.any { it.id == into && it.tier == Tier.PRIVATE })
            db.withTransaction {
                dao.hand(from, into, Box.VAULT.name)
                dao.deleteContact(from)
                db.due().forgetVault()
            }
            contactState.value = loadContacts()
        }
    }

    /** What was stored before someone became private must not stay in the open. */
    private suspend fun hideHistory(contact: Contact, newlyPrivate: Boolean) {
        val names = Names(contact)
        db.withTransaction {
            val rows = dao.messagesOutside(Box.VAULT.name).filter { row ->
                if (row.contactId == contact.id) return@filter true
                val message = open(MessagePayload.serializer(), row.data) ?: return@filter false
                if (contact.kind == ContactKind.GROUP) {
                    names.matches(row.packageName, message.group)
                } else {
                    // Their lines in other groups stay, as the engine would treat new ones.
                    (message.group == null || contact.includeGroups) && names.matches(row.packageName, message.sender)
                }
            }
            rows.map { it.id }.chunked(500).forEach { dao.move(it, Box.VAULT.name, contact.id) }
            db.due().forgetVault()
            val seen = dao.allSeen().filter { row ->
                open(SeenPayload.serializer(), row.data)?.let(names::matches) == true
            }
            seen.map { it.id }.chunked(500).forEach { dao.deleteSeen(it) }
            if (newlyPrivate) {
                dao.clearDebug()
                // What was shared is a copy of it too.
                exports.deleteRecursively()
            }
        }
    }

    override suspend fun updateSettings(change: (GuardSettings) -> GuardSettings) {
        ready.await()
        writing.withLock {
            val before = settingsState.value
            var next = change(before)
            // What can't be seen can't be changed, or what is sealed would be written over.
            if (!typedRead && prefs.contains(TYPED)) next = next.copy(words = before.words, answers = before.answers)
            store(next)
            settingsState.value = next
            if (before.debugLogging && !next.debugLogging) forgetLog()
        }
    }

    override fun messages(box: Box): Flow<List<StoredMessage>> {
        val opened = openedRows.getValue(box)
        return read(box, dao.messages(box.name), opened)
    }

    override fun latest(box: Box): Flow<List<StoredMessage>> = read(box, dao.latest(box.name), OpenedRows())

    override fun unreadCount(box: Box, except: Set<Long>): Flow<Int> = dao.unread(box.name, except).distinctUntilChanged()

    override suspend fun recent(box: Box, packageName: String, until: Long, limit: Int): List<StoredMessage> =
        withContext(Dispatchers.Default) { dao.recent(box.name, packageName, until, limit).mapNotNull { stored(box, it) } }

    private fun stored(box: Box, row: MessageRow, opened: OpenedRows<MessagePayload>? = null): StoredMessage? {
        val load = { open(MessagePayload.serializer(), row.data) }
        val message = (if (opened == null) load() else opened.of(row.id, load)) ?: return null
        return StoredMessage(
            row.id, box, row.contactId, row.packageName, message.group, message.sender, message.text,
            row.time, row.read, message.key, message.mine,
        )
    }

    override fun apps(box: Box): Flow<List<String>> = dao.apps(box.name)

    private fun read(box: Box, table: Flow<List<MessageRow>>, opened: OpenedRows<MessagePayload>): Flow<List<StoredMessage>> =
        // Read again once the key is there: nothing in the table changes to say so.
        table.combine(keyMissing) { rows, _ -> rows }.map { rows ->
            opened.retain(rows.mapTo(HashSet()) { it.id })
            rows.mapNotNull { stored(box, it, opened) }
        }.flowOn(Dispatchers.Default).onStart { opened.hold() }.onCompletion { opened.release() }

    override fun unreadCount(box: Box): Flow<Int> = dao.unread(box.name)

    override fun unreadByContact(box: Box): Flow<List<Unread>> = dao.unreadByContact(box.name).distinctUntilChanged()

    override suspend fun addMessages(messages: List<StoredMessage>) {
        if (messages.isEmpty()) return
        db.withTransaction {
            // One at a time: "the test is cancelled" must find the test that came with it.
            messages.forEach {
                val hash = listOf(it.packageName, it.groupName ?: it.senderName, it.senderName, it.time.toString(), it.text)
                val (due, payload) = roomDues.dated(it, MessagePayload(it.groupName, it.senderName, it.text, it.notificationKey.take(KEY_MAX), it.mine))
                val row = MessageRow(
                    hash = crypto.fingerprint(hash.joinToString("\u0000")),
                    box = it.box.name,
                    contactId = it.contactId,
                    packageName = it.packageName,
                    time = it.time,
                    read = it.read,
                    data = seal(MessagePayload.serializer(), payload),
                    due = due,
                )
                dao.insertMessages(listOf(row))
            }
            messages.map { it.box }.distinct().forEach { box ->
                when (box) {
                    Box.QUIET -> trim(box, QUIET_CAP)
                    Box.INBOX -> trim(box, INBOX_CAP)
                    Box.VAULT -> Unit
                }
            }
            messages.filter { it.box != Box.VAULT }.distinctBy { it.box to it.packageName }.forEach { dao.trimDated(it.box.name, it.packageName, DATED_CAP) }
            messages.filter { it.box == Box.VAULT && it.notificationKey == POSED && it.contactId != null }.distinctBy { it.contactId to it.packageName }
                .forEach { dao.trimPosed(it.contactId!!, it.packageName, POSED_CAP) }
        }
    }

    /** Room is made where the most is, so that one app can't push out what came from the others. */
    private suspend fun trim(box: Box, cap: Int) {
        for ((app, count) in overfull(dao.held(box.name).associate { it.packageName to it.count }, cap)) dao.dropOldest(box.name, app, count)
    }

    override suspend fun markRead(box: Box, contactId: Long?, packageName: String?) = dao.markRead(box.name, contactId, packageName)

    override suspend fun markRead(box: Box, chat: Chat) = dao.markRead(
        dao.messagesSince(chat.contactId, chat.packageName, 0).filter { row ->
            row.box == box.name && !row.read && open(MessagePayload.serializer(), row.data).let { it?.group == chat.group && it?.key == chat.key }
        }.map { it.id },
    )

    override suspend fun dropWordless(contactId: Long, packageName: String, from: Long) =
        dao.deleteMessages(dao.messagesSince(contactId, packageName, from).filter { open(MessagePayload.serializer(), it.data)?.text in setOf(WORDLESS, UNSURE) }.map { it.id })

    override suspend fun clear(box: Box, contactId: Long?) {
        if (box != Box.VAULT || contactId == null) return dao.clear(box.name, contactId)
        // All of it, also what tells of something still to come. Nor may a copy set aside go on holding it.
        dao.eraseVault(contactId)
        damage.dropCopies()
    }

    override fun seenSenders(): Flow<List<SeenSender>> = combine(dao.seen(), contactState) { rows, contacts ->
        val private = contacts.filter { it.tier == Tier.PRIVATE }.map(::Names)
        rows.mapNotNull { row ->
            val seen = open(SeenPayload.serializer(), row.data) ?: return@mapNotNull null
            if (private.any { it.matches(seen) }) return@mapNotNull null
            SeenSender(row.id, seen.packageName, seen.name, seen.isGroup, seen.handles, row.lastSeen)
        }
    }.flowOn(Dispatchers.Default)

    override suspend fun recordSeen(sender: SeenSender) {
        awaitReady()
        writing.withLock {
            val payload = SeenPayload(sender.packageName, sender.displayName, sender.isGroup, sender.handles)
            if (contactState.value.any { it.tier == Tier.PRIVATE && Names(it).matches(payload) }) return
            val fingerprint = crypto.fingerprint(
                "${sender.packageName}\u0000${sender.isGroup}\u0000${TextCleaner.key(sender.displayName)}",
            )
            val old = dao.seenBy(fingerprint)
            val handles = (sender.handles + old?.let { open(SeenPayload.serializer(), it.data) }?.handles.orEmpty())
                .distinct().sortedBy { it.type }.take(12)
            val merged = SeenPayload(sender.packageName, sender.displayName, sender.isGroup, handles)
            dao.upsertSeen(
                SeenRow(old?.id ?: 0, fingerprint, sender.lastSeen, seal(SeenPayload.serializer(), merged)),
            )
            if (dao.seenCount() > SEEN_CAP) {
                val rows = dao.allSeen().sortedBy { it.lastSeen }.groupBy { open(SeenPayload.serializer(), it.data)?.packageName.orEmpty() }
                overfull(rows.mapValues { it.value.size }, SEEN_CAP).forEach { (app, count) -> dao.deleteSeen(rows.getValue(app).take(count).map { it.id }) }
            }
        }
    }

    private fun logFloor() = clock() - DEBUG_KEPT_MILLIS

    private suspend fun expireLog() = dao.expireDebug(logFloor())

    /** Switched off, nothing of it stays, nor of what was shared from it. */
    private suspend fun forgetLog() {
        dao.clearDebug()
        exports.deleteRecursively()
    }

    override fun debugLog(): Flow<List<DebugEntry>> = dao.debug().map { rows ->
        rows.filter { it.time >= logFloor() }.mapNotNull { row ->
            val entry = open(DebugPayload.serializer(), row.data) ?: return@mapNotNull null
            DebugEntry(row.id, row.time, entry.raw, entry.reason, entry.sample)
        }
    }.flowOn(Dispatchers.Default)

    override suspend fun logRaw(raw: RawNotification, reason: String, seen: Seen?) {
        // Here, so that no caller can forget. [raw] may be masked already, so the real one is asked too.
        val secret = NeverKeep.isIn(raw) || seen != null && NeverKeep.isIn(seen.raw)
        fun clean(one: RawNotification, drop: Boolean = NeverKeep.isIn(one)) = if (drop) NeverKeep.strip(one) else one
        // Should the copy ever fail to build, the entry itself is still worth having.
        val sample = seen?.let {
            val safe = it.copy(raw = clean(it.raw, secret), active = it.active.map { other -> clean(other) })
            runCatching { shareable(safe, reason) }.getOrNull()
        }
        val data = seal(DebugPayload.serializer(), DebugPayload(clean(raw, secret), reason, sample))
        db.withTransaction {
            dao.insertDebug(DebugRow(time = clock(), data = data))
            expireLog()
            dao.trimDebug(DEBUG_CAP)
        }
    }

    override suspend fun clearDebugLog() {
        dao.clearDebug()
        writing.withLock { roomHabits.clear() }
    }

    private fun shareable(seen: Seen, told: String) = Pseudonyms(crypto::fingerprint).sample(
        seen.raw, seen.contacts, seen.settings, seen.replay, seen.active, Expect.of(seen.decision), told,
    )

    private fun belongs(contact: Contact, chat: SeenSender): Boolean =
        Names(contact).matches(SeenPayload(chat.packageName, chat.displayName, chat.isGroup, chat.handles)) ||
            privateIn(chat.packageName, chat.displayName, chat.isGroup, chat.handles, listOf(contact))

    /** Every way a contact can be written down, for matching what is already stored. */
    private class Names(private val contact: Contact) {
        private val handles = contact.handles + Handle(null, HandleType.NAME, contact.name)

        private fun applying(packageName: String) =
            handles.filter { it.packageName == null || AppNames.samePackage(it.packageName!!, packageName) }

        fun matches(packageName: String, shown: String?): Boolean {
            if (shown == null) return false
            val key = TextCleaner.key(shown)
            val phone = TextCleaner.phone(shown)
            return applying(packageName).any {
                TextCleaner.key(it.value.removePrefix("@")) == key ||
                    (phone != null && TextCleaner.phone(it.value) == phone)
            }
        }

        fun matches(seen: SeenPayload): Boolean {
            if (seen.isGroup != (contact.kind == ContactKind.GROUP)) return false
            val own = applying(seen.packageName)
            return matches(seen.packageName, seen.name) || seen.handles.any { handle ->
                when (handle.type) {
                    // Written differently from place to place, so compared like names.
                    HandleType.NAME, HandleType.USERNAME, HandleType.PHONE -> matches(seen.packageName, handle.value)
                    else -> own.any { it.type == handle.type && it.value == handle.value }
                }
            }
        }
    }

    companion object {
        /** How many to drop from which app, always from the one with the most, until [cap] are left. */
        internal fun overfull(held: Map<String, Int>, cap: Int): Map<String, Int> {
            var over = held.values.sum() - cap
            val left = held.toMutableMap()
            while (over > 0) {
                val (app, most) = left.maxBy { it.value }
                // Down to the next one in a single step, as there can be many.
                val next = left.filterKeys { it != app }.values.maxOrNull() ?: 0
                val gone = minOf(over, maxOf(most - next, 1))
                left[app] = most - gone
                over -= gone
            }
            return left.mapValues { held.getValue(it.key) - it.value }.filterValues { it > 0 }
        }

        /** Dates found in messages, for each app and box. */
        const val DATED_CAP = 200
        /** Messages that only used a private person's name, for each app. */
        const val POSED_CAP = 50
        const val QUIET_CAP = 1000
        const val INBOX_CAP = 2000
        const val DEBUG_CAP = 200
        const val SEEN_CAP = 200
        private const val DEBUG_KEPT_MILLIS = 7 * 24 * 60 * 60_000L
        private const val KEY_TRIES = 15
        /** A notification's key holds the app's own tag, which has no limit of its own. */
        private const val KEY_MAX = 2_000
        private const val SETTINGS = "settings"
        private const val TYPED = "typed"
        private const val PREFS = "guard_settings"
        private const val MARK = "marker"
        private const val CLEANED = "never_read_cleaned"
        private const val BATCH = 200
    }
}
