package com.anuj.notifguard.service

import android.content.Context
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.ChatOpener
import com.anuj.notifguard.FakeCrypto
import com.anuj.notifguard.Opened
import com.anuj.notifguard.PingPlayer
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.DefaultGuardEngine
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.Chat
import com.anuj.notifguard.data.Crypto
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.data.RoomGuardRepository
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.overlay.BannerPresenter
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class FakeShade : ShadeControl {
    val shown = LinkedHashMap<String, RawNotification>()
    val cancelled = mutableListOf<String>()

    override fun cancel(key: String) {
        cancelled += key
        if (ignores-- > 0) return
        val gone = shown.remove(key) ?: return
        // Android drops a summary's children with it.
        if (gone.isGroupSummary) shown.values.removeAll { it.groupKey == gone.groupKey }
    }

    var reads = 0

    /** How many removals Android drops before it obeys. */
    var ignores = 0

    override fun active() = shown.values.toList().also { reads++ }

    override fun shows(key: String, postTime: Long) = shown[key]?.postTime == postTime

    override fun has(key: String) = key in shown
}

/** A key of its own means a phone of its own: over another's database it would read as a lost key. */
private fun wipe(context: Context) {
    context.deleteDatabase("guard.db")
    File(context.noBackupFilesDir, "guard.db.marker").delete()
}

/** The real extractor, engine, processor and repository, with recording stand-ins for the phone. */
@OptIn(ExperimentalCoroutinesApi::class)
class Rig(
    vararg contacts: Contact,
    private val phonesOf: (String) -> List<String> = { emptyList() },
    crypto: Crypto? = null,
    settings: (GuardSettings) -> GuardSettings = { it },
) {
    val context: Context = ApplicationProvider.getApplicationContext()
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    val repository = RoomGuardRepository(context.also { if (crypto == null) wipe(it) }, crypto ?: FakeCrypto(), io)

    val shade = FakeShade()

    val banners = mutableListOf<Banner>()
    val pinged = mutableListOf<String>()
    val opened = mutableListOf<String>()
    val links = mutableListOf<String?>()
    var opens = Opened.ACTION
    val replies = Replies()
    var locked = false
    /** What the lock screen says: how many, or null. */
    var onLock: Int? = null
    var notesAllowed = true
    var firstFrame: Deferred<Long>? = null
    var animation: Deferred<String>? = null

    init {
        runBlocking {
            repository.awaitReady()
            contacts.forEach { repository.saveContact(it) }
            repository.updateSettings(settings)
        }
    }

    /** What the overlay calls when the screen goes off on a private banner. */
    var handBack: (Banner.Private) -> Unit = {}

    private val presenter = object : BannerPresenter {
        override val canDraw = true
        override fun handBack(back: (Banner.Private) -> Unit) {
            handBack = back
        }

        override fun show(banner: Banner) {
            banners += banner
        }

        override fun dismissAll() = banners.clear()
        override fun reword(contactId: Long, instead: String, text: String) = banners.replaceAll {
            if (it is Banner.Private && it.contact.id == contactId && it.text == instead) it.copy(text = text) else it
        }

        override fun takeFirstFrame() = firstFrame
        override fun takeAnimation() = animation
    }

    private val player = object : PingPlayer {
        override fun ping(contact: Contact) {
            pinged += contact.name
        }

        override fun pingDefault() {
            pinged += "default"
        }
    }

    private val opener = object : ChatOpener {
        override fun open(notificationKey: String, packageName: String, link: String?): Opened {
            opened += notificationKey
            links += link
            return opens
        }

        override val answerable = replies.answerable
        override fun heard(key: String, postTime: Long, chat: Chat) = replies.heard(key, postTime, chat)
        override fun reply(chat: Chat, text: String) = false
    }

    /** A new processor and engine remember nothing, like a restarted app process. */
    fun newProcessor(
        source: GuardRepository = repository,
        phonesKnown: (String) -> List<String>? = phonesOf,
        reading: kotlin.coroutines.CoroutineContext = kotlin.coroutines.EmptyCoroutineContext,
        main: CoroutineScope = CoroutineScope(Dispatchers.Unconfined),
        clock: () -> Long = System::currentTimeMillis,
        pings: PingPlayer = player,
        alarm: (Long?) -> Unit = {},
        saveNote: SaveNote? = null,
        trace: (Throwable) -> Unit = {},
    ) = GuardProcessor(
        DefaultGuardEngine(), source, presenter, pings, opener, { locked },
        main, io, clock = clock, againAlarm = alarm, phonesOf = phonesOf, looks = listOf(0, 0, 0),
        phonesKnown = phonesKnown, reading = reading,
        saveNote = saveNote, retryWaits = listOf(0, 0, 0), trace = trace,
        lockNote = object : LockNote {
            override fun show(count: Int) = notesAllowed.also { if (it) onLock = count }
            override fun clear() { onLock = null }
        },
    )

    val processor = newProcessor()

    /** Returns whether the notification was taken out of the shade. */
    fun post(sbn: StatusBarNotification, replay: Boolean = false, through: GuardProcessor = processor) =
        post(RawExtractor.extract(sbn), replay, through)

    fun post(raw: RawNotification, replay: Boolean = false, through: GuardProcessor = processor): Boolean {
        shade.shown[raw.key] = raw
        val before = shade.cancelled.size
        through.process(raw, shade, replay)
        return raw.key in shade.cancelled.drop(before)
    }

    fun remove(sbn: StatusBarNotification) {
        shade.shown.remove(sbn.key)
        processor.removed(shade)
    }

    fun box(box: Box) = runBlocking {
        processor.flush()
        repository.messages(box).first()
    }

    fun seen() = runBlocking {
        processor.flush()
        repository.seenSenders().first()
    }

    fun log() = runBlocking {
        processor.flush()
        repository.debugLog().first()
    }
}
