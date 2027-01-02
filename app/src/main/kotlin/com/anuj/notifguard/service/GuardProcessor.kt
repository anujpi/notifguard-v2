package com.anuj.notifguard.service

import android.app.Notification
import com.anuj.notifguard.ChatOpener
import com.anuj.notifguard.Opened
import com.anuj.notifguard.PingPlayer
import com.anuj.notifguard.core.AlertKind
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.ConversationKind
import com.anuj.notifguard.core.Decision
import com.anuj.notifguard.core.DefaultIdentityMatcher
import com.anuj.notifguard.core.GuardEngine
import com.anuj.notifguard.core.IdentityMatcher
import com.anuj.notifguard.core.Insist
import com.anuj.notifguard.core.NeverKeep
import com.anuj.notifguard.core.NeverRead
import com.anuj.notifguard.core.ParsedMessage
import com.anuj.notifguard.core.PrivateReveal
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.RawPerson
import com.anuj.notifguard.core.Shade
import com.anuj.notifguard.core.StoreIn
import com.anuj.notifguard.core.TextCleaner
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.UNSURE
import com.anuj.notifguard.core.WORDLESS
import com.anuj.notifguard.core.inMode
import com.anuj.notifguard.core.instagramSender
import com.anuj.notifguard.core.touchesPrivate
import com.anuj.notifguard.core.withPhones
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.Chat
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.data.POSED
import com.anuj.notifguard.data.Seen
import com.anuj.notifguard.data.SeenSender
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.overlay.Answering
import com.anuj.notifguard.overlay.Banner
import com.anuj.notifguard.overlay.BannerPresenter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/** The part of the notification shade the processor may touch. */
interface ShadeControl {
    fun cancel(key: String)
    fun active(): List<RawNotification>

    /** The rest of [of]'s bundle, which is all the engine looks at. */
    fun siblings(of: RawNotification): List<RawNotification> = active().filter {
        !it.isGroupSummary && it.key != of.key && it.packageName == of.packageName && it.groupKey == of.groupKey
    }

    /** Whether exactly this post is still showing, and not one that has replaced it. */
    fun shows(key: String, postTime: Long): Boolean

    /** Whether a notification of this key is still there: not read, not swiped away. */
    fun has(key: String): Boolean
}

/**
 * Carries out the engine's decisions. All entry points run on one thread (main), in arrival order.
 * Shade changes happen before anything that does IO; storage is queued behind them.
 */
class GuardProcessor(
    private val engine: GuardEngine,
    stored: GuardRepository,
    private val banners: BannerPresenter,
    private val pings: PingPlayer,
    private val chats: ChatOpener,
    private val isLocked: () -> Boolean,
    private val main: CoroutineScope,
    io: CoroutineScope,
    private val matcher: IdentityMatcher = DefaultIdentityMatcher(),
    private val clock: () -> Long = System::currentTimeMillis,
    /** The numbers the phone's contacts hold for a contact link. */
    private val phonesOf: (uri: String) -> List<String> = { emptyList() },
    /** The same without looking: null when that takes a look, which may be slow. */
    private val phonesKnown: (uri: String) -> List<String>? = phonesOf,
    /** Where slow reading is done, so that it never holds up a banner that is on screen. */
    private val reading: CoroutineContext = EmptyCoroutineContext,
    /** When to look whether something private has really gone, in milliseconds after one another. */
    private val looks: List<Long> = listOf(300, 1_000, 3_000),
    private val lockNote: LockNote? = null,
    againAlarm: (Long?) -> Unit = {},
    /** Opens the app to answer the notification [key] of a picked person or group. */
    private val answer: (contactId: Long, key: String) -> Unit = { _, _ -> },
    saveNote: SaveNote? = null,
    retryWaits: List<Long> = listOf(500, 2_000, 5_000),
    /** Writes a fault down. */
    private val trace: (Throwable) -> Unit = {},
) {
    private class Waiting(val raw: RawNotification, val shade: ShadeControl, val replay: Boolean)

    private class Missed(val contactId: Long, val text: String, val packageName: String, val count: Int, val open: () -> Opened)

    private val waiting = ArrayDeque<Waiting>()
    private var ready = false
    /** By contact, in the order they first wrote. */
    private val missed = LinkedHashMap<Long, Missed>()
    /** Whether the lock screen took the last note, or null when none was tried. */
    private var noted: Boolean? = null
    private val repository = Keeping(stored, saveNote, retryWaits, trace)
    /** When each chat was last recorded as seen, and as what. */
    private val recorded = object : LinkedHashMap<String, SeenSender>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SeenSender>) = size > 200
    }
    private val insist = Insist()
    private val habits = HabitWatch(matcher) { chat, answered, mark -> writes.trySend { repository.habits.signal(chat, answered, mark) } }
    /** Who the phone rang for, and for which notification. [cut] is when that one went, or 0. */
    private class Rung(val who: Long, val key: String, val cut: Long = 0)
    private var rung: Rung? = null
    private val writes = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    val again = Again(repository, pings, ::banner, ::logAgain, ::flush, main, clock, ::hidden, reading, againAlarm)

    init {
        banners.handBack(::setAside)
        io.launch {
            for (write in writes) {
                // One failed write must not stop the ones behind it.
                runCatching { write() }
            }
        }
        main.launch {
            repository.awaitReady()
            ready = true
            while (waiting.isNotEmpty()) waiting.removeFirst().let { identified(it.raw, it.shade, it.replay) }
        }
    }

    fun process(raw: RawNotification, shade: ShadeControl, replay: Boolean = false) {
        // Before contacts are loaded nobody would count as private, so hold on to it.
        if (!ready) waiting.addLast(Waiting(raw, shade, replay)) else identified(raw, shade, replay)
    }

    /** Somebody linked by number may have to be looked up first. Nothing else waits for that. */
    private fun identified(raw: RawNotification, shade: ShadeControl, replay: Boolean) = safely(raw, replay) {
        val arrived = clock()
        val unknown = if (repository.contacts.value.none(::byNumber)) emptySet() else raw.links().filter { phonesKnown(it) == null }.toSet()
        if (unknown.isEmpty()) return@safely handle(raw, shade, replay, arrived)
        main.launch {
            runCatching {
                withContext(reading) {
                    // A group can name many people; what isn't found in time counts as unknown.
                    unknown.forEach { if (clock() - arrived < LOOKUP_MILLIS) phonesOf(it) }
                }
            }.onFailure(trace)
            safely(raw, replay) { handle(raw, shade, replay, arrived) }
        }
    }

    /** A fault in one notification must not take the listener, or those behind it, with it. */
    private inline fun safely(raw: RawNotification, replay: Boolean, work: () -> Unit) {
        runCatching(work).onFailure {
            val audible = !replay && !raw.isOngoing && !raw.isGroupSummary && raw.importance >= 3
            failed(it, raw.packageName, raw.messages.isNotEmpty() || raw.people.isNotEmpty(), audible)
        }
    }

    /**
     * Apps make no sound of their own while the guard is on, so one that could not be dealt with still gets the default
     * ping. Where it might be from somebody private it stays silent, as a ping would tell on them.
     */
    fun failed(error: Throwable, packageName: String, conversation: Boolean, audible: Boolean) {
        trace(error)
        if (!audible) return
        runCatching {
            // Without the contacts nobody can be told apart.
            if (!ready || repository.locked.value || !repository.settings.value.at(clock()).guardOn) return
            val private = repository.contacts.value.filter { it.enabled && it.tier == Tier.PRIVATE }
            val theirs = private.isNotEmpty() && (
                conversation || packageName in AppNames.social || packageName in AppNames.mail || packageName in AppNames.sms ||
                    private.any { c -> c.handles.any { it.packageName == packageName } }
                )
            if (!theirs) pings.pingDefault()
        }.onFailure(trace)
    }

    private val passedOn = LinkedHashSet<String>()

    /**
     * A notification that is never read. It stays where it is; all that can be done is to ping for it, on nothing but
     * which app it came from.
     */
    fun passed(key: String, packageName: String, postTime: Long, importance: Int, replay: Boolean, flags: Int) {
        if (replay || !ready || repository.locked.value || importance < 3) return
        val unheard = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY
        if (flags and unheard != 0) return
        val now = clock()
        val (_, settings) = repository.settings.value.at(now).inMode(repository.contacts.value.map { it.standing(now) }, now)
        if (!settings.guardOn) return
        val asked = when (packageName) {
            // Banks mail far more than they have to say.
            in AppNames.mail -> false
            in NeverRead.moneyApps -> settings.moneyOut
            // The phone's SMS app, whichever that is.
            else -> settings.codesThrough || settings.moneyOut
        }
        if (!asked && packageName !in settings.allowedPackages) return
        if (!passedOn.add("$key|$postTime")) return
        if (passedOn.size > PASSED_KEPT) passedOn.remove(passedOn.first())
        pings.pingDefault()
    }

    /** Why a notification that would have gone is left where it is, or null. Never for somebody private: hiding goes on. */
    private fun held(decision: Decision): String? {
        if (decision.shade != Shade.CANCEL || decision.contact?.tier == Tier.PRIVATE) return null
        if (repository.failing) return ". Left in the shade: messages can't be saved just now"
        val raw = decision.parsed.raw
        val empty = decision.parsed.messages.isEmpty() && (raw.bigText ?: raw.text ?: raw.title).isNullOrBlank()
        return if (decision.reason == "tucked" && empty) ". Left in the shade: it has no words to keep" else null
    }

    private fun RawNotification.links() = (people + messages.mapNotNull { it.sender }).mapNotNull { it.uri }.filter { it.startsWith("content:") }

    /** A bundle summary that names a private person can go once its other chats have. */
    fun removed(shade: ShadeControl) {
        if (!ready) return
        val contacts = repository.contacts.value
        if (contacts.none { it.enabled && it.tier == Tier.PRIVATE }) return
        // Every private message is itself a removal, so this runs just as its animation starts: not on the main thread.
        main.launch {
            runCatching { withContext(reading) { engine.leakingSummaries(known(shade.active(), contacts, phonesOf), contacts) } }
                .getOrNull()?.takeIf { it.isNotEmpty() } ?: return@launch
            // Somebody else's chat may have joined meanwhile, and would go along.
            engine.leakingSummaries(known(shade.active(), contacts), contacts).forEach(shade::cancel)
        }
    }

    /** A notification left the shade: a call that stopped ringing, or what was rung for, now seen. */
    fun gone(key: String) {
        insist.gone(key, clock())
        rung?.let { if (it.key == key) rung = Rung(it.who, key, cut = clock()) }
        pings.hush(key)
    }

    /** A notification left the shade, [opened] when that was by his tap. */
    fun left(key: String, opened: Boolean) = habits.left(key, opened)

    /** Whether [posted] may be a private person's. Then nothing of it is ever played. */
    fun mayBePrivate(posted: RawNotification): Boolean {
        if (repository.locked.value) return true
        val contacts = repository.contacts.value
        return touchesPrivate(known(listOf(posted), contacts).single(), contacts)
    }

    /**
     * They gave up while it still rang. Its card takes the ringing with it, as it does when he turns the call down, but
     * only this way a missed call follows, and then it goes on.
     */
    private fun hungUp(who: Long, at: Long) = rung?.let { it.who == who && (it.cut == 0L || at - it.cut < HUNG_UP_MILLIS) } == true

    private fun calls(decision: Decision, at: Long) {
        val parsed = decision.parsed
        val ringing = parsed.kind == ConversationKind.INCOMING_CALL
        if (!ringing && parsed.kind != ConversationKind.MISSED_CALL) return
        // Anybody can call themselves that.
        if (decision.stranger) return
        val who = decision.contact?.takeIf { it.ringTwice && it.tier == Tier.PICKED && it.kind == ContactKind.PERSON } ?: return
        if (ringing && Insist.talking(parsed.raw)) {
            insist.answered(who.id)
            rung = null
            pings.hush()
        } else if (!pings.inCall && (insist.heard(who.id, parsed, at) || !ringing && hungUp(who.id, at))) {
            rung = Rung(who.id, parsed.raw.key).takeIf { ringing }
            pings.ringThrough(parsed.raw.key)
        }
    }

    /** Shows what arrived from private people while the phone was locked, one after the other. */
    fun unlocked() {
        val waited = missed.values.toList()
        missed.clear()
        lockNote?.clear()
        waited.forEach { m ->
            val contact = repository.contacts.value.firstOrNull { it.id == m.contactId && it.tier == Tier.PRIVATE }
            if (contact != null) showPrivate(contact, m.text, m.count, m.packageName, m.open)
        }
    }

    /** A private banner the screen went off on before he had opened it waits for the unlock, like those that came while locked. */
    private fun setAside(banner: Banner.Private) {
        val message = (banner.onOpen as? Tapped)?.message ?: return
        // Anything already waiting for them came later, so its words are the newer ones.
        val since = missed[message.contactId]
        val words = since?.text?.ifEmpty { null } ?: banner.text
        val from = since?.takeIf { it.text.isNotEmpty() } ?: message
        missed[message.contactId] = Missed(message.contactId, words, from.packageName, banner.count + (since?.count ?: 0), from.open)
        if (isLocked()) noteOnLock()
    }

    private fun noteOnLock() {
        if (repository.settings.value.privateOnLock) noted = lockNote?.show(missed.values.sumOf { it.count })
    }

    /** The ping and banner a message would bring, with nothing stored, remembered or counted. For the self-test. */
    fun rehearse(decision: Decision) = announce(decision)

    /** Returns once everything queued for storage so far has been written. */
    suspend fun flush() {
        val done = CompletableDeferred<Unit>()
        writes.send { done.complete(Unit) }
        done.await()
    }

    /** Looks numbers up only when someone is linked by one, so nobody else's contact is ever read. */
    private fun known(
        raws: List<RawNotification>,
        contacts: List<Contact>,
        phones: (String) -> List<String> = { phonesKnown(it).orEmpty() },
    ): List<RawNotification> = if (contacts.none(::byNumber)) raws else raws.map { it.withPhones(phones) }

    /** A number typed as a name, or a private person called by one, counts too: the matcher treats them alike. */
    private fun byNumber(contact: Contact) =
        // Somebody picked has to be known while switched off too, or their app would sound for them. With words to look
        // for, so does anybody private, or a word of theirs would reach a banner; likewise with anything else that gets through.
        (contact.enabled || contact.tier == Tier.PICKED || repository.settings.value.let { it.words.isNotEmpty() || it.urgentThrough || it.codesThrough }) && (contact.handles.any { it.type == HandleType.PHONE } ||
            (contact.handles.filter { it.type == HandleType.NAME }.map { it.value } + contact.name).any { TextCleaner.phone(it) != null })

    private fun handle(posted: RawNotification, shade: ShadeControl, replay: Boolean, arrived: Long) {
        // Nobody is known and nothing can be stored, so it stays where Android put it. Swept once the key is back.
        if (repository.locked.value) return
        // Somebody's time to come back may have passed a moment ago.
        // A mode that is on rests whoever it doesn't name.
        val (contacts, settings) = repository.settings.value.at(arrived).inMode(repository.contacts.value.map { it.standing(arrived) }, arrived)
        val raw = known(listOf(posted), contacts).single()
        // Only bundle handling looks at the rest of the shade, and reading it is not free: every
        // notification there is copied again, so it happens only if the engine actually asks.
        val active = object : AbstractList<RawNotification>() {
            private val read by lazy { known(shade.siblings(raw), contacts) }
            override val size get() = read.size
            override fun get(index: Int) = read[index]
        }
        val decision = engine.decide(raw, contacts, settings, active, replay)

        val held = held(decision)
        if (decision.shade == Shade.CANCEL && held == null) shade.cancel(raw.key)
        noted = null
        // Queued before anything is shown, so that what has gone from the shade is on its way to being kept.
        val parts = listOf(decision) + decision.asides
        parts.forEach(::store)
        announce(decision)
        val sounded = pings.takeSaid().takeIf { decision.alert != AlertKind.NONE }
        decision.asides.forEach(::announce)
        val onLock = when (noted) {
            true -> ". The lock screen says so"
            false -> ". The lock screen can't say so: notifications are off"
            null -> ""
        }
        val announced = clock()
        parts.forEach { part ->
            chatOf(part)?.let { chats.heard(raw.key, raw.postTime, it) }
            remember(part)
        }
        learn(decision)
        // Only for suggesting: a fault here must not count as one in the notification.
        // Apps put codes in titles too, and a title is who it is from.
        if (!secret(decision)) runCatching { habits.posted(decision.parsed, repository.contacts.value, replay) }.onFailure(trace)
        parts.forEach { again.posted(it, shade, arrived, replay) }
        if (!replay && settings.guardOn) calls(decision, arrived)
        val hiding = decision.shade == Shade.CANCEL && decision.contact?.tier == Tier.PRIVATE
        val noise = raw.category == "progress" || raw.category == "transport"
        val logs = settings.debugLogging && !noise
        val frame = if (logs && decision.showBanner) banners.takeFirstFrame() else null
        val animation = if (logs && decision.showBanner) banners.takeAnimation() else null
        // Only a summary line is judged by the rest of the shade, which has then been read already.
        val others = if (logs && raw.isGroupSummary) active.filterNot { it.unread } else emptyList()
        val timing = if (decision.alert == AlertKind.NONE) "" else timing(decision, arrived, announced)
        fun log(outcome: String) {
            if (!logs) return
            val seen = Seen(raw, contacts, settings, replay, others, decision)
            writes.trySend { repository.logRaw(engine.redactForLog(raw, contacts), decision.reason + timing + whose(decision.contact) + held.orEmpty() + outcome, seen) }
        }
        val unseen = when {
            !decision.showBanner || frame != null -> ""
            !banners.canDraw -> ". No banner: Show over other apps is off"
            isLocked() -> ". No banner: the phone was locked$onLock"
            else -> ". No banner of its own: another was up"
        }
        if (!hiding && frame == null && (sounded == null || !logs)) return log(unseen)
        main.launch {
            val heard = sounded?.takeIf { logs }?.let { ". " + (withTimeoutOrNull(FRAME_WAIT_MILLIS) { it.await() } ?: "Sound: it didn't start in time") }.orEmpty()
            val shown = frame?.let { withTimeoutOrNull(FRAME_WAIT_MILLIS) { it.await() }?.let { ". On screen: $it ms" } ?: ". On screen: not within $FRAME_WAIT_MILLIS ms" }.orEmpty()
            val gone = if (hiding) hidden(raw, shade) else ""
            val played = animation?.let { ". " + (withTimeoutOrNull(ANIMATION_WAIT_MILLIS) { it.await() } ?: "Animation: it did not end") }.orEmpty()
            log(heard + shown + unseen + gone + played + if (frame == null) "" else banners.motion())
        }
    }

    private fun secret(decision: Decision) = decision.contact == null && NeverKeep.isIn(decision.parsed.raw)

    private fun hidden(decision: Decision): Boolean {
        val parsed = decision.parsed
        val message = decision.hit ?: decision.newMessages.lastOrNull() ?: return false
        val private = repository.contacts.value.filter { it.enabled && it.tier == Tier.PRIVATE }.map { it.copy(includeGroups = true) }
        if (private.isEmpty()) return false
        // Their number may only matter since they became private.
        val raw = known(listOf(parsed.raw.copy(messages = parsed.raw.messages.filter { it.sender == message.sender })), private).single()
        return matcher.match(parsed.copy(raw = raw, sender = raw.messages.lastOrNull()?.sender ?: message.sender ?: parsed.sender), private) != null
    }

    private fun logAgain(raw: RawNotification, reason: String) {
        val contacts = repository.contacts.value
        writes.trySend { repository.logRaw(engine.redactForLog(raw, contacts), reason) }
    }

    /** Who an answer to this notification would reach. Filed just as its messages are, in [store]. */
    private fun chatOf(decision: Decision): Chat? {
        val parsed = decision.parsed
        // Nothing is ever sent back into a notification that only used their name.
        val contact = decision.contact?.takeIf { it.id != 0L && !decision.posed && !decision.stranger } ?: return null
        return when (parsed.kind) {
            ConversationKind.DIRECT -> Chat(contact.id, parsed.raw.packageName, null, parsed.raw.key)
            // A group that doesn't say its name would pass for a chat with them alone.
            ConversationKind.GROUP -> parsed.conversationName?.let { Chat(contact.id, parsed.raw.packageName, it, parsed.raw.key) }
            else -> null
        }
    }

    /** Android may drop a removal, or the app may be updating its notification just then, so it is looked at and asked again. */
    private suspend fun hidden(raw: RawNotification, shade: ShadeControl): String {
        val popup = if (raw.importance >= 4) ". ${AppNames.label(raw.packageName)}'s own pop-up is on and may flash first" else ""
        looks.forEachIndexed { tries, wait ->
            delay(wait)
            if (!shade.shows(raw.key, raw.postTime)) {
                return popup + if (tries == 0) ". Its notification is gone" else ". Its notification is gone, after ${tries + 1} tries"
            }
            shade.cancel(raw.key)
        }
        return "$popup. Its notification would not go"
    }

    /** Keeps the account number of a private person on Instagram, so the next one is known whatever name it shows. */
    private fun learn(decision: Decision) {
        val contact = decision.contact?.takeIf { it.tier == Tier.PRIVATE && it.id != 0L } ?: return
        val sender = decision.parsed.raw.instagramSender ?: return
        if (decision.parsed.kind != ConversationKind.DIRECT || decision.parsed.raw.doubted || !contact.canLearn(sender)) return
        // By a chat he linked, not by the name he made up for them, which a stranger may have too.
        if (matcher.match(decision.parsed, listOf(contact.copy(name = ""))) == null) return
        writes.trySend {
            val now = repository.contacts.value.firstOrNull { it.id == contact.id }
            if (now != null && now.tier == Tier.PRIVATE && now.canLearn(sender)) {
                repository.saveContact(now.copy(handles = now.handles + Handle(AppNames.INSTAGRAM, HandleType.PERSON_KEY, sender)))
            }
        }
    }

    /** A few, not one: a stranger who shows their name first would otherwise keep the real one from ever being known. */
    private fun Contact.canLearn(account: String) =
        handles.filter { it.packageName == AppNames.INSTAGRAM && it.type == HandleType.PERSON_KEY }.let { known -> known.size < ACCOUNTS && known.none { it.value == account } }

    /** Where the time went, so a slow banner can be blamed on the right one: the chat app, Android or this app. */
    /** Every private person is called "Private" in the log. The number tells one from another and says no more. */
    private fun whose(contact: Contact?) = if (contact?.tier == Tier.PRIVATE) ". Private person ${contact.id}" else ""

    private fun timing(decision: Decision, arrived: Long, announced: Long): String {
        val posted = decision.parsed.raw.postTime
        val sent = decision.newMessages.lastOrNull()?.time?.takeIf { decision.parsed.raw.messages.isNotEmpty() && it in 1..posted }
        return buildString {
            if (sent != null) append(". Sent to posted: ${posted - sent} ms")
            append(". Posted to here: ${(arrived - posted).coerceAtLeast(0)} ms. Raku: ${announced - arrived} ms")
        }
    }

    /** Somebody he didn't pick has no contact. This one stands in for their chat on the banner, and is never saved or filed. */
    private fun unpicked(decision: Decision): Contact {
        val parsed = decision.parsed
        val raw = parsed.raw
        val group = parsed.kind == ConversationKind.GROUP
        val shown = parsed.conversationName ?: raw.title.takeUnless { group }
        // Below zero, where no saved contact is, and the chat's own: two chats never take each other's banner.
        val chat = "${raw.packageName}|${raw.shortcutId ?: shown?.let(TextCleaner::key) ?: raw.key}"
        return Contact(
            id = -1 - (chat.hashCode().toLong() and 0xFFFFFFFFL),
            name = TextCleaner.display(shown).ifEmpty { if (group) "Group" else AppNames.label(raw.packageName) },
            kind = if (group) ContactKind.GROUP else ContactKind.PERSON,
        )
    }

    private fun announce(decision: Decision) {
        val contact = decision.contact
        val shown = contact ?: decision.hit?.let { unpicked(decision) }
        if (decision.showBanner && shown != null) banner(decision, shown)
        else if (contact != null && !decision.posed) decision.newMessages.lastOrNull()?.text?.takeIf { it != WORDLESS && it != UNSURE }?.let { words ->
            // WhatsApp's line for all chats was first, and this is what it did not say.
            missed[contact.id]?.takeIf { it.text == WORDLESS }?.let { missed[contact.id] = Missed(it.contactId, words, it.packageName, it.count, it.open) }
            banners.reword(contact.id, WORDLESS, words)
        }
        when (decision.alert) {
            AlertKind.PICKED, AlertKind.PRIVATE -> contact?.let(pings::ping)
            AlertKind.DEFAULT -> pings.pingDefault()
            AlertKind.NONE -> Unit
        }
    }

    private fun banner(decision: Decision, contact: Contact) {
        val parsed = decision.parsed
        val raw = parsed.raw
        val message = decision.hit ?: decision.newMessages.lastOrNull() ?: return
        val locked = isLocked()
        val open = opener(decision, contact)
        if (contact.tier == Tier.PRIVATE) {
            val count = decision.newMessages.size
            val words = if (decision.posed) "" else message.text
            if (locked) {
                val before = missed[contact.id]
                // What came by name alone takes nothing from what is already waiting.
                val kept = before?.takeIf { decision.posed }
                missed[contact.id] = Missed(
                    contact.id, kept?.text ?: words, kept?.packageName ?: raw.packageName, (before?.count ?: 0) + count, kept?.open ?: open,
                )
                noteOnLock()
            } else {
                showPrivate(contact, words, count, raw.packageName, open)
            }
            return
        }
        if (locked) return
        val app = AppNames.label(raw.packageName) + if (decision.stranger) ", a chat you didn't link" else ""
        val tapped: () -> Unit = { open() }
        // Only for somebody picked; whether their app takes an answer is asked later.
        val answering = chatOf(decision)?.takeIf { contact.tier == Tier.PICKED && contact.id > 0 }?.let { chat ->
            Answering({ !isLocked() && chat in chats.answerable.value }, { answer(chat.contactId, chat.key) })
        }
        banners.show(
            if (parsed.kind == ConversationKind.GROUP) {
                Banner.Group(
                    contact, parsed.conversationName ?: contact.name.takeIf { contact.kind == ContactKind.GROUP } ?: "Group", discreetName(senderName(decision, message), message.sender ?: parsed.sender), app,
                    message.text, tapped, answer = answering,
                )
            } else {
                Banner.Person(contact, app, message.text, tapped, answer = answering)
            },
        )
    }

    /** What a tap on this message's banner does. It opens first, and writes to the debug log what came of it. */
    private fun opener(decision: Decision, contact: Contact): () -> Opened {
        val raw = decision.parsed.raw
        val reason = decision.reason
        val link = if (decision.posed || decision.stranger) null else chatLink(raw.packageName, raw.shortcutId, contact.takeIf { decision.parsed.kind != ConversationKind.GROUP && it.kind == ContactKind.PERSON })
        return {
            val from = clock()
            // Without its key there is only the app itself to open.
            val opened = chats.open(if (decision.posed) "" else raw.key, raw.packageName, link)
            val took = clock() - from
            if (repository.settings.value.debugLogging) {
                val contacts = repository.contacts.value
                writes.trySend { repository.logRaw(engine.redactForLog(raw, contacts), "$reason${whose(contact)}. Tap: ${opened.said}, $took ms") }
            }
            opened
        }
    }

    private fun showPrivate(contact: Contact, text: String, count: Int, packageName: String, open: () -> Opened) {
        // No words to show: only the animation, and a tap.
        val reveal = if (text.isEmpty()) PrivateReveal.ANIMATION_ONLY else repository.settings.value.privateReveal
        banners.show(Banner.Private(contact, text, count, reveal, onOpen = Tapped(Missed(contact.id, text, packageName, count, open))))
    }

    /** What a tap on a private banner does. It carries what is needed to show the banner again. */
    private inner class Tapped(val message: Missed) : () -> Unit {
        override fun invoke() {
            // He is reading that app's messages in the chat now.
            if (message.open().reachedChat) writes.trySend { repository.markRead(Box.VAULT, message.contactId, message.packageName) }
        }
    }

    private fun senderName(decision: Decision, message: ParsedMessage): String {
        val parsed = decision.parsed
        val name = TextCleaner.display(message.sender?.name ?: parsed.sender?.name)
        return name.ifEmpty {
            parsed.conversationName.takeIf { parsed.kind != ConversationKind.GROUP }
                ?: decision.contact?.takeIf { it.tier == Tier.PRIVATE }?.name
                ?: parsed.raw.title
                ?: AppNames.label(parsed.raw.packageName)
        }
    }

    /** In someone else's group the private person goes unnamed, in a banner and in the boxes that anyone may open. */
    private fun discreetName(name: String, sender: RawPerson?): String {
        val key = TextCleaner.key(name)
        val phones = (sender?.phones.orEmpty() + name).mapNotNull(TextCleaner::phone)
        val ids = setOfNotNull(sender?.key, sender?.uri)
        val private = repository.contacts.value.any { contact ->
            contact.enabled && contact.tier == Tier.PRIVATE &&
                (contact.handles.any { it.value in ids } || (contact.handles.map { it.value.removePrefix("@") } + contact.name).any {
                    TextCleaner.key(it) == key || TextCleaner.phone(it)?.let { own -> own in phones } == true
                })
        }
        return if (private) "Someone" else name
    }

    private fun store(decision: Decision) {
        val box = when (decision.storeIn) {
            StoreIn.NONE -> return
            StoreIn.INBOX -> Box.INBOX
            StoreIn.QUIET -> Box.QUIET
            StoreIn.VAULT -> Box.VAULT
        }
        val parsed = decision.parsed
        val raw = parsed.raw
        val group = parsed.conversationName.takeIf { parsed.kind == ConversationKind.GROUP }
        val messages = decision.newMessages.map {
            StoredMessage(
                id = 0,
                box = box,
                contactId = decision.contact?.id,
                packageName = raw.packageName,
                groupName = group,
                senderName = senderName(decision, it).let { name ->
                    if (group != null && box != Box.VAULT) discreetName(name, it.sender ?: parsed.sender) else name
                },
                text = it.text,
                // Android says when it was posted; an app may write any time at all.
                time = if (it.time in 1..raw.postTime) it.time else raw.postTime,
                read = false,
                notificationKey = if (decision.posed) POSED else raw.key,
            )
        }
        val contact = decision.contact?.id
        writes.trySend {
            // The line for all chats came first, without words; these are them.
            if (contact != null && decision.newMessages.none { it.text == WORDLESS || it.text == UNSURE }) {
                repository.dropWordless(contact, raw.packageName, raw.postTime - TWIN_MILLIS)
            }
            repository.addMessages(messages)
        }
    }

    /** Records who can be linked to a contact with a tap. The repository drops private people. */
    private fun remember(decision: Decision) {
        val parsed = decision.parsed
        val chat = parsed.kind == ConversationKind.DIRECT || parsed.kind == ConversationKind.GROUP ||
            parsed.kind == ConversationKind.MISSED_CALL
        // Words held back leave only the app's name, which is nobody to link.
        if (!chat || decision.contact?.tier == Tier.PRIVATE || parsed.raw.hidden || secret(decision)) return
        val raw = parsed.raw
        val handles = matcher.handlesFor(parsed)
        fun seen(name: String?, isGroup: Boolean, own: (String) -> Boolean) {
            val display = TextCleaner.display(name)
            if (display.isEmpty() || NeverKeep.holds(display, raw.packageName)) return
            val sender = SeenSender(0, raw.packageName, display, isGroup, handles.filter { own(it.value) }, raw.postTime)
            val chat = "${raw.packageName}|$isGroup|${TextCleaner.key(display)}"
            val last = recorded[chat]
            // A busy group would otherwise write the same rows for every message.
            if (last != null && last.displayName == display && last.handles.containsAll(sender.handles) &&
                sender.lastSeen - last.lastSeen in 0 until SEEN_AGAIN_MILLIS
            ) return
            recorded[chat] = sender
            writes.trySend { repository.recordSeen(sender) }
        }
        if (parsed.kind == ConversationKind.GROUP) {
            val person = parsed.sender
            val group = TextCleaner.key(parsed.conversationName)
            val mine = setOfNotNull(person?.key, person?.uri)
            val spoken = TextCleaner.key(person?.name)
            val phone = TextCleaner.phone(person?.name)
                ?: TextCleaner.jidPhone(person?.key)
                ?: person?.uri?.takeIf { it.startsWith("tel:") }?.let(TextCleaner::phone)
            seen(parsed.conversationName, true) { it == raw.shortcutId || TextCleaner.key(it) == group }
            if (discreetName("", person).isEmpty()) seen(person?.name, false) { it in mine || TextCleaner.key(it) == spoken || it == phone }
        } else {
            seen(parsed.conversationName ?: parsed.sender?.name, false) { true }
        }
    }

    private companion object {
        /** Instagram accounts remembered for one private person. */
        const val ACCOUNTS = 5
        const val PASSED_KEPT = 200
        const val LOOKUP_MILLIS = 1_500L
        const val HUNG_UP_MILLIS = 10_000L
        const val SEEN_AGAIN_MILLIS = 5 * 60_000L
        /** How long a chat's own notification may trail WhatsApp's line for all chats. */
        const val TWIN_MILLIS = 3_000L
        const val FRAME_WAIT_MILLIS = 2_000L
        const val ANIMATION_WAIT_MILLIS = 6_000L
    }
}
