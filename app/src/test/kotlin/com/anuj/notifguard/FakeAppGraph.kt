package com.anuj.notifguard

import com.anuj.notifguard.data.chat
import android.graphics.Paint
import android.graphics.Canvas
import android.graphics.Bitmap
import android.content.Intent
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Aura
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.RawMessage
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.RawPerson
import com.anuj.notifguard.core.Sample
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.ChatHabit
import com.anuj.notifguard.data.Habits
import com.anuj.notifguard.data.Chat
import com.anuj.notifguard.data.DebugEntry
import com.anuj.notifguard.data.Seen
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.data.SeenSender
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.overlay.BannerPresenter
import com.anuj.notifguard.service.UpdateState
import com.anuj.notifguard.service.Updates
import com.anuj.notifguard.ui.VaultLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class FakeHabits : Habits {
    val kept = MutableStateFlow<List<ChatHabit>>(emptyList())
    val signals = mutableListOf<Triple<String, Boolean, Long>>()
    override fun all(): Flow<List<ChatHabit>> = kept.asStateFlow()
    override suspend fun signal(chat: SeenSender, answered: Boolean, mark: Long) {
        signals += Triple(chat.displayName, answered, mark)
    }
    override suspend fun notNow(id: Long) = kept.update { all ->
        all.map { if (it.chat.id == id) it.copy(notNows = it.notNows + 1, hiddenUntil = System.currentTimeMillis() + 60_000) else it }
    }
}

class FakeRepository : GuardRepository {
    override val habits = FakeHabits()
    override val contacts = MutableStateFlow<List<Contact>>(emptyList())
    override val settings = MutableStateFlow(GuardSettings(setupDone = true))
    val stored = MutableStateFlow<List<StoredMessage>>(emptyList())
    val seen = MutableStateFlow<List<SeenSender>>(emptyList())
    val log = MutableStateFlow<List<DebugEntry>>(emptyList())
    override val locked = MutableStateFlow(false)
    override val damaged = MutableStateFlow(false)
    override suspend fun clearDamaged() {
        damaged.value = false
        locked.value = false
    }

    override suspend fun awaitReady() {}
    override suspend fun saveContact(contact: Contact): Long {
        if (locked.value) return 0
        val id = contact.id.takeIf { it != 0L } ?: ((contacts.value.maxOfOrNull { it.id } ?: 0) + 1)
        if (contact.tier != Tier.PRIVATE && contacts.value.any { it.id == id && it.tier == Tier.PRIVATE }) {
            stored.update { all -> all.map { if (it.contactId == id && it.box == Box.VAULT) it.copy(box = Box.INBOX) else it } }
        }
        contacts.update { list -> list.filter { it.id != id } + contact.copy(id = id) }
        return id
    }
    override suspend fun deleteContact(id: Long) {
        stored.update { all -> all.filter { it.contactId != id || it.box != Box.VAULT } }
        contacts.update { list -> list.filter { it.id != id } }
    }
    override suspend fun tuck(id: Long) = stored.update { all -> all.map { if (it.contactId == id) it.copy(box = Box.VAULT) else it } }
    override suspend fun fold(from: Long, into: Long) {
        stored.update { all -> all.map { if (it.contactId == from) it.copy(contactId = into, box = Box.VAULT) else it } }
        deleteContact(from)
    }
    override suspend fun updateSettings(change: (GuardSettings) -> GuardSettings) = settings.update(change)
    override fun messages(box: Box): Flow<List<StoredMessage>> =
        stored.map { all -> all.filter { it.box == box }.sortedByDescending { it.time } }
    override fun unreadCount(box: Box): Flow<Int> = stored.map { all -> all.count { it.box == box && !it.read } }
    override suspend fun addMessages(messages: List<StoredMessage>) = stored.update { it + messages }
    override suspend fun markRead(box: Box, contactId: Long?, packageName: String?) = stored.update { all ->
        all.map { if (it.box == box && (contactId == null || it.contactId == contactId) && (packageName == null || it.packageName == packageName)) it.copy(read = true) else it }
    }
    override suspend fun markRead(box: Box, chat: Chat) = stored.update { all -> all.map { if (it.box == box && it.chat == chat) it.copy(read = true) else it } }
    override suspend fun dropWordless(contactId: Long, packageName: String, from: Long) = Unit
    override suspend fun clear(box: Box, contactId: Long?) =
        stored.update { all -> all.filter { it.box != box || (contactId != null && it.contactId != contactId) } }
    override fun seenSenders(): Flow<List<SeenSender>> = seen.asStateFlow()
    override suspend fun recordSeen(sender: SeenSender) = seen.update { it + sender }
    override fun debugLog(): Flow<List<DebugEntry>> = log.asStateFlow()
    override suspend fun logRaw(raw: RawNotification, reason: String, seen: Seen?) =
        log.update { it + DebugEntry(it.size + 1L, System.currentTimeMillis(), raw, reason) }
    override suspend fun clearDebugLog() = log.update { emptyList() }
}

class FakeAccess : SystemAccess {
    var current = AccessStatus(notificationAccess = true, listenerConnected = true, overlay = true, unrestrictedBattery = true)
    var samsung = true
    override fun status() = current
    override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    override fun notificationAccessIntent() = Intent("fake.access")
    override fun appInfoIntent() = Intent("fake.appinfo")
    override fun overlayIntent() = Intent("fake.overlay")
    override fun batteryIntent() = Intent("fake.battery")
    override fun alarmsIntent() = Intent("fake.alarms")
    override fun neverSleepingIntent() = if (samsung) Intent("fake.sleep") else null
    override fun notificationSettingsIntent(packageName: String) = Intent("fake.notifications")
    override fun launchableApps() = listOf(
        InstalledApp("com.phonepe.app", "PhonePe"),
        InstalledApp("in.swiggy.android", "Swiggy"),
        InstalledApp("com.ubercab", "Uber"),
        InstalledApp(AppNames.GMAIL, "Gmail"),
        InstalledApp(AppNames.INSTAGRAM, "Instagram"),
        InstalledApp(AppNames.SAMSUNG_DIALER, "Phone"),
        InstalledApp(AppNames.WHATSAPP, "WhatsApp"),
    ).sortedBy { it.label }
    /** Made up, but as different from each other as real ones. */
    override fun appIcon(packageName: String, side: Int): Bitmap? {
        val app = launchableApps().firstOrNull { it.packageName == packageName } ?: return null
        val ground = intArrayOf(0xFF25D366.toInt(), 0xFFE1306C.toInt(), 0xFF5F259F.toInt(), 0xFFFC8019.toInt(), 0xFF101010.toInt(), 0xFFF5F5F5.toInt(), 0xFF2F80ED.toInt())
        val i = listOf("WhatsApp", "Instagram", "PhonePe", "Swiggy", "Uber", "Gmail", "Phone").indexOf(app.label)
        return Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { b ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = side * 0.55f; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
            val canvas = Canvas(b)
            canvas.drawColor(ground[i])
            paint.color = if (app.label == "Gmail") 0xFFD93025.toInt() else 0xFFFFFFFF.toInt()
            canvas.drawText(app.label.take(1), side / 2f, side * 0.7f, paint)
        }
    }
}

class FakeVault(var hasLock: Boolean = true, var succeeds: Boolean = false) : VaultLock {
    private val state = MutableStateFlow(false)
    override val unlocked = state.asStateFlow()
    override fun available() = hasLock
    var prompts = 0
    override fun unlock(onError: (String) -> Unit) {
        prompts++
        if (succeeds) state.value = true
    }
    override fun lock() {
        state.value = false
    }
}

class FakeUpdates : Updates {
    override val state = MutableStateFlow<UpdateState>(UpdateState.Unknown)
    override val auto = MutableStateFlow(true)
    val did = mutableListOf<String>()
    var allowed = true
    override fun setAuto(on: Boolean) {
        auto.value = on
    }
    override fun look() {
        did += "look"
    }
    override fun lookNowAndThen() {
        did += "now and then"
    }
    override fun download() {
        did += "download"
    }
    override fun installIntent() = Intent(if (allowed) "fake.install" else "fake.allow")
    override fun mayInstall() = allowed
}

class FakeGraph : AppGraph {
    override val updates = FakeUpdates()
    override val repository = FakeRepository()
    override val access = FakeAccess()
    val shown = mutableListOf<Banner>()
    val pinged = mutableListOf<Contact>()
    val opened = mutableListOf<String>()
    val answerable = MutableStateFlow(emptySet<Chat>())
    val replied = mutableListOf<Pair<Chat, String>>()
    /** Whether a chat app accepts an answer. */
    var takes = true
    override val banners = object : BannerPresenter {
        override val canDraw = true
        override fun show(banner: Banner) {
            shown += banner
        }
        override fun dismissAll() {}
    }
    override val chats = object : ChatOpener {
        override fun open(notificationKey: String, packageName: String, link: String?): Opened {
            opened += notificationKey
            return Opened.ACTION
        }
        override val answerable = this@FakeGraph.answerable
        override fun heard(key: String, postTime: Long, chat: Chat) = Unit
        override fun reply(chat: Chat, text: String): Boolean {
            if (takes) replied += chat to text else answerable.value -= chat
            return takes
        }
    }
    var quietWhy: String? = null
    override val pings = object : PingPlayer {
        override fun ping(contact: Contact) {
            pinged += contact
        }
        override fun pingDefault() {}
        override val quiet get() = quietWhy
    }
}

/** Realistic data: two people, a college group, and a private contact. */
object Demo {
    const val PRIVATE_NAME = "Priya Nair"
    private val now = System.currentTimeMillis()
    private fun ago(minutes: Int) = now - minutes * 60_000L
    private fun wa(value: String, type: HandleType = HandleType.NAME) = Handle(AppNames.WHATSAPP, type, value)

    val rahul = Contact(
        1, "Rahul", aura = Aura.EMBER, includeGroups = true,
        handles = listOf(wa("Rahul Sharma"), wa("919812345210@s.whatsapp.net", HandleType.SHORTCUT_ID), Handle(AppNames.SAMSUNG_DIALER, HandleType.PHONE, "+91 98123 45210"), Handle(AppNames.INSTAGRAM, HandleType.USERNAME, "rahul.sh")),
    )
    val aman = Contact(2, "Aman", aura = Aura.OCEAN, symbol = "⚽", handles = listOf(wa("Aman Verma")))
    val college = Contact(3, "College Gang", ContactKind.GROUP, aura = Aura.GOLD, symbol = "🎓", handles = listOf(wa("College Gang 🎓")))
    val private = Contact(4, PRIVATE_NAME, tier = Tier.PRIVATE, aura = Aura.ORCHID, symbol = "🌙", handles = listOf(wa(PRIVATE_NAME)))

    private fun msg(id: Long, box: Box, contact: Long?, sender: String, text: String, minutes: Int, group: String? = null, app: String = AppNames.WHATSAPP, read: Boolean = true) =
        StoredMessage(id, box, contact, app, group, sender, text, ago(minutes), read, "key-$id")

    val messages = listOf(
        msg(1, Box.INBOX, 1, "Rahul", "bro are you coming to the library or should I keep the seat", 4, read = false),
        msg(2, Box.INBOX, 3, "Sneha", "Lab got shifted to 3 pm, tell everyone", 19, "College Gang 🎓", read = false),
        msg(3, Box.INBOX, 2, "Aman", "match at 7, don't be late this time", 95, app = AppNames.INSTAGRAM),
        msg(4, Box.INBOX, 1, "Rahul", "sent you the notes", 60 * 26),
        msg(5, Box.INBOX, 3, "Karan", "who has the DBMS assignment?", 60 * 27, "College Gang 🎓"),
        msg(10, Box.QUIET, null, "Mummy's Kitchen", "Today's thali: rajma chawal, ₹90", 30),
        msg(11, Box.QUIET, null, "Vivek", "anyone up for chai", 41, "Hostel B Wing"),
        msg(12, Box.QUIET, null, "Nikhil", "the wifi is down again", 44, "Hostel B Wing"),
        msg(13, Box.QUIET, null, "meera.k", "liked your story", 130, app = AppNames.INSTAGRAM),
        msg(14, Box.QUIET, null, "Swiggy", "Flat 50% off till midnight. Your cart misses you.", 200, app = "in.swiggy.android"),
        msg(20, Box.VAULT, 4, PRIVATE_NAME, "did you eat?", 60 * 25),
        msg(21, Box.VAULT, 4, PRIVATE_NAME, "I saved you the window seat", 52),
        msg(22, Box.VAULT, 4, PRIVATE_NAME, "call me when you're alone, I have to tell you something funny", 8),
    )

    val seen = listOf(
        SeenSender(1, AppNames.WHATSAPP, "Rahul Sharma", false, rahul.handles.take(2), ago(4)),
        SeenSender(2, AppNames.WHATSAPP, "Sneha Iyer", false, listOf(wa("Sneha Iyer")), ago(19)),
        SeenSender(3, AppNames.WHATSAPP, "Karan Malhotra", false, listOf(wa("Karan Malhotra")), ago(60 * 27)),
        SeenSender(4, AppNames.INSTAGRAM, "ishita.draws", false, listOf(Handle(AppNames.INSTAGRAM, HandleType.USERNAME, "ishita.draws")), ago(60 * 3)),
        SeenSender(5, AppNames.WHATSAPP, "Hostel B Wing", true, listOf(wa("Hostel B Wing")), ago(41)),
    )

    private val raw = RawNotification(
        key = "0|com.whatsapp|1|chat|10234", packageName = AppNames.WHATSAPP, template = "android.app.Notification\$MessagingStyle",
        category = "msg", channelId = "individual_chat_defaults_1", title = "Rahul Sharma", text = "bro are you coming",
        messages = listOf(RawMessage("bro are you coming", ago(4), RawPerson("Rahul Sharma"))),
    )
    val log = listOf(
        DebugEntry(1, ago(4), raw, "picked-direct", Sample("DIRECT", "Rahul Sharma", raw = raw)),
        DebugEntry(2, ago(19), raw.copy(key = "2", title = "College Gang 🎓: Sneha Iyer", conversationTitle = "College Gang 🎓", isGroupConversation = true), "picked-group"),
        DebugEntry(3, ago(200), raw.copy(key = "3", packageName = "in.swiggy.android", title = "Flat 50% off till midnight", messages = emptyList()), "silenced"),
        DebugEntry(4, ago(8), raw.copy(key = "4", title = PRIVATE_NAME), "secret-entry"),
    )

    fun graph(privateContact: Boolean = true): FakeGraph = FakeGraph().apply {
        repository.contacts.value = listOfNotNull(rahul, aman, college, private.takeIf { privateContact })
        repository.stored.value = messages
        repository.seen.value = seen
        repository.log.value = log
    }

    /** Six to stress the layout: ordinary, long, a phone number, an Indian script, a group that won't stop. */
    val names = listOf("Rahul", "CSE Third Year 2027 (Section B, official, no spam)", "Aman", "+91 98123 45210", "अनुष्का शर्मा", "Venkatanarasimharajuvaripeta Subramaniam")

    fun full(privateContact: Boolean = true): FakeGraph = graph(privateContact).apply {
        val six = names.mapIndexed { i, name ->
            Contact(
                i + 1L + (if (i > 2) 10 else 0), name, if (i == 1) ContactKind.GROUP else ContactKind.PERSON,
                aura = Aura.entries[(i * 3) % 8], symbol = if (i == 2) "⚽" else null, enabled = i != 3, handles = listOf(wa(name)),
            )
        }
        repository.contacts.value = six + listOfNotNull(private.takeIf { privateContact })
        repository.stored.value = six.mapIndexed { i, c ->
            msg(
                100L + i, Box.INBOX, c.id, if (i == 1) "Venkata Subramaniam" else c.name,
                if (i % 2 == 0) "ok" else "the hall ticket PDF is on the portal now, download it before the site goes down again and send me yours also",
                7 + i * 190, group = names[1].takeIf { i == 1 }, read = i > 1,
            )
        } + messages.filter { it.box != Box.INBOX }
    }
}
