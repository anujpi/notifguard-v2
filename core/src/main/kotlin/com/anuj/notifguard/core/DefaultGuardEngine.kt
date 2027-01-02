package com.anuj.notifguard.core

/** What is kept when WhatsApp only says that someone wrote. */
const val WORDLESS = "New message. WhatsApp didn't say what."

/** What is kept when WhatsApp's count went down with a private person still the newest: he read some, and they may have written since. */
const val UNSURE = "There may be another message. WhatsApp only changed its count."

class DefaultGuardEngine(
    private val parser: NotificationParser = DefaultNotificationParser(),
    private val matcher: IdentityMatcher = DefaultIdentityMatcher(),
    private val deduper: MessageDeduper = MessageDeduper(),
    /** What got through for trying again, kept where a restart finds it. */
    private val urgentKeys: UrgentKeys = UrgentKeys.NONE,
) : GuardEngine {

    private class Told(val count: Int, val at: Long, val who: Any?, val doubted: Boolean)
    private enum class Growth { NONE, UNSURE, NEW, /** More than the chats' own notifications account for. */ UNHEARD }
    private class Announced(val at: Long, val byLine: Boolean, var twin: Boolean = false)

    /** WhatsApp's one line for all unread chats, as last posted, by app. */
    private val told = HashMap<String, Told>()
    private val announced = HashMap<Long, Announced>()

    /** When a chat of people he didn't pick last pinged for one of his words. */
    private val wordPings = recent()
    /** When something that only used a private person's name was last heard, by contact and app. */
    private val posedPings = recent()

    private fun recent() = object : LinkedHashMap<String, Long>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>) = size > KEPT
    }

    private val through = GettingThrough(deduper)
    private val cantWait = CantWait()

    /** Notifications that got through, so that looking over the shade again leaves them in it. */
    private val gotThrough = LinkedHashSet<String>()

    /** Messages that came in chats' own notifications since the line was last posted, by app. */
    private val heard = HashMap<String, Int>()

    /**
     * With several chats unread, WhatsApp may post nothing but "7 messages from 4 chats", which still says whose the
     * newest is. Seen as that person's chat, it can be matched like one.
     */
    private fun newest(raw: RawNotification): ParsedNotification? {
        if (raw.isGroupSummary || raw.packageName !in AppNames.whatsApp || count(raw) == null) return null
        val person = raw.people.distinct().singleOrNull()
        if (person == null && (raw.shortcutId == null || raw.people.isNotEmpty())) return null
        val group = raw.shortcutId.orEmpty().endsWith("@g.us")
        val message = ParsedMessage(WORDLESS, raw.postTime, person)
        return ParsedNotification(raw, if (group) ConversationKind.GROUP else ConversationKind.DIRECT, person?.name.takeIf { !group }, person, listOf(message))
    }

    private fun count(raw: RawNotification) = lineCount.find(raw.text.orEmpty().trim())?.groupValues?.get(1)?.toIntOrNull()

    /** The line is posted again when a chat is read elsewhere, so only more messages are surely a new one. */
    private fun growth(raw: RawNotification): Growth {
        val now = count(raw) ?: return Growth.NONE
        val who = raw.people.singleOrNull()?.let { it.uri ?: it.key ?: it.name } ?: raw.shortcutId
        val own = heard.remove(raw.packageName) ?: 0
        val before = told[raw.packageName]
        val growth = when {
            before == null -> Growth.NEW
            now > before.count -> if (now - before.count > own) Growth.UNHEARD else Growth.NEW
            // As many or fewer after a while, or as many from someone else: he read them since and it started again.
            raw.postTime - before.at > AFRESH || now == before.count && who != before.who -> Growth.NEW
            // Once is enough to send him looking.
            now < before.count && !before.doubted -> Growth.UNSURE
            else -> Growth.NONE
        }
        told[raw.packageName] = Told(now, raw.postTime, who, growth == Growth.UNSURE || growth == Growth.NONE && before?.doubted == true)
        return growth
    }

    /** False when the same message was just announced from its other notification, the chat's own or the line. */
    private fun firstToTell(contact: Contact, raw: RawNotification, byLine: Boolean, unheard: Boolean = false): Boolean {
        val last = announced[contact.id]
        if (!unheard && last != null && last.byLine != byLine && !last.twin && raw.postTime - last.at < REPOST_WINDOW) {
            // Each has one twin. Another one is another message.
            last.twin = true
            if (!byLine) heard.computeIfPresent(raw.packageName) { _, n -> n - 1 }
            return false
        }
        announced[contact.id] = Announced(raw.postTime, byLine)
        return true
    }

    override fun decide(
        raw: RawNotification,
        contacts: List<Contact>,
        settings: GuardSettings,
        active: List<RawNotification>,
        replay: Boolean,
    ): Decision {
        val parsed = parser.parse(raw)
        val match = matcher.match(parsed, contacts)
        /** Somebody he picked and then switched off. */
        // Everyone is passed on, for the apps their chats are linked from.
        fun off(seen: ParsedNotification): Contact? = contacts.map { it.copy(enabled = !it.enabled && it.tier == Tier.PICKED) }
            .let { all -> if (all.none { it.enabled }) null else matcher.match(seen, all) }?.takeIf { !it.inGroup || it.contact.includeGroups }?.contact
        val private = match?.contact?.takeIf { it.tier == Tier.PRIVATE } ?: mentioned(parsed, contacts)
        val posed = match?.nameOnly == true
        // With words missing here the shade is the only place that has them all; only hiding comes before that.
        val removable = raw.isClearable && !raw.isOngoing && parsed.kind != ConversationKind.INCOMING_CALL && (!raw.cut || private != null)

        fun decision(
            reason: String,
            shade: Shade = Shade.KEEP,
            alert: AlertKind = AlertKind.NONE,
            banner: Boolean = false,
            store: StoreIn = StoreIn.NONE,
            contact: Contact? = private ?: match?.contact,
            new: List<ParsedMessage> = emptyList(),
            hit: ParsedMessage? = null,
            asides: List<Decision> = emptyList(),
        ): Decision {
            // A copy without its words: the real one is the only place they are.
            val bare = raw.hidden && private == null
            // For nobody he picked, a code or bank text is never kept, so it must not leave the shade either.
            val secret = contact == null && NeverKeep.isIn(raw)
            // In a group he didn't pick, only what the picked person wrote themselves is kept whatever it says.
            val others = contact != null && contact.tier == Tier.PICKED && contact.kind == ContactKind.PERSON && match?.inGroup == true && match.contact == contact
            val said = if (secret) keepable(raw, new) else if (others) ofOthers(contact!!, parsed, new) else new
            val kept = if (said.isEmpty() || bare) StoreIn.NONE else store
            val left = bare || secret
            val told = if (!secret || shade != Shade.CANCEL) reason else if (reason == "summary-tucked") "summary" else "silenced"
            return Decision(if (left) Shade.KEEP else shade, alert, banner, kept, contact, parsed, said, told, hit, asides, posed && contact?.tier == Tier.PRIVATE, match?.stranger == true && contact == match.contact)
        }

        if (parsed.kind == ConversationKind.INCOMING_CALL) return decision("call")
        // Before "ongoing": a delivery on its way is often just that.
        if (private == null && match == null && settings.guardOn) {
            cantWait.judge(parsed, settings)?.takeIf { off(parsed) == null }?.let {
                val new = if (raw.isOngoing || parsed.kind == ConversationKind.OTHER) emptyList() else unseen(parsed)
                val alert = if (it.ping && !replay) AlertKind.DEFAULT else AlertKind.NONE
                return decision(it.reason, alert = alert, store = StoreIn.QUIET, contact = null, new = new)
            }
        }
        if (raw.isOngoing) return decision("ongoing")

        // Cancelling a summary takes its children with it.
        val holdsOthers by lazy { raw.isGroupSummary && hasOtherChildren(raw, active, contacts) }

        val newest = if (parsed.kind == ConversationKind.BUNDLE_SUMMARY) newest(raw) else null
        val growth = if (newest != null) growth(raw) else Growth.NONE
        val whose = newest?.let { matcher.match(it, contacts) }
        // Writing in a group isn't writing to him, unless their groups count too.
        val named = private?.takeIf { newest?.kind != ConversationKind.GROUP || it.includeGroups }
        if (newest != null && whose == null && named == null && private != null) return decision("summary", contact = null)
        // Off only for a while: nothing is heard of it, but it waits in the Inbox.
        val waits = newest?.takeIf { whose == null && named == null }?.let(::off)?.takeIf { it.backAt != null }
        if (newest != null && waits != null) {
            val fresh = growth >= Growth.NEW && firstToTell(waits, raw, byLine = true, unheard = growth == Growth.UNHEARD)
            return Decision(Shade.KEEP, AlertKind.NONE, false, if (fresh) StoreIn.INBOX else StoreIn.NONE, waits, newest, if (fresh) newest.messages else emptyList(), "off-line")
        }
        if (newest != null && (whose != null || named != null)) {
            val contact = if (whose?.contact?.tier == Tier.PRIVATE) whose.contact else named ?: whose!!.contact
            val hide = contact.tier == Tier.PRIVATE
            val muted = whose?.inGroup == true && !contact.includeGroups
            val sure = growth >= Growth.NEW && (hide || !muted) && firstToTell(contact, raw, byLine = true, unheard = growth == Growth.UNHEARD)
            // It goes from the shade, so a doubtful one is kept too, without a ping.
            val doubtful = growth == Growth.UNSURE && hide && !replay
            val fresh = sure || doubtful
            val announce = sure && !replay && (hide || settings.guardOn)
            return Decision(
                shade = if (hide && removable) Shade.CANCEL else Shade.KEEP,
                alert = if (!announce) AlertKind.NONE else if (hide) AlertKind.PRIVATE else AlertKind.PICKED,
                showBanner = announce && (hide || settings.bannersOn && !(settings.skipBannerWhenAppPopsUp && raw.importance >= 4)),
                storeIn = if (!fresh) StoreIn.NONE else if (hide) StoreIn.VAULT else StoreIn.INBOX,
                contact = contact,
                parsed = newest,
                newMessages = if (sure) newest.messages else if (doubtful) newest.messages.map { it.copy(text = UNSURE) } else emptyList(),
                reason = if (hide) "private-line" else "picked-line",
            )
        }

        if (parsed.kind == ConversationKind.BUNDLE_SUMMARY) {
            fun pickedNamed() = contacts.any {
                it.enabled && it.tier == Tier.PICKED && PrivateMentions(it, raw.packageName).inSummary(raw)
            }
            // The line for all chats is all there is of that message, so it only goes if it can be kept.
            val line = raw.packageName in AppNames.whatsApp && !raw.isGroupSummary && count(raw) != null
            return when {
                private != null && removable && !holdsOthers -> decision("private-summary", Shade.CANCEL)
                private != null -> decision("summary-kept")
                settings.guardOn && settings.way(raw.packageName) == AppWay.QUIET && removable && (!line || newest != null) &&
                    !pickedNamed() && !hasChildren(raw, active) ->
                    if (newest == null || NeverKeep.isIn(raw)) decision("summary-tucked", Shade.CANCEL, contact = null)
                    else tuckedLine(newest, growth >= Growth.NEW)
                else -> decision("summary")
            }
        }

        val isChat = parsed.kind != ConversationKind.OTHER
        // A private one is gone from the shade, so the same words again a while later must not be lost.
        val new = if (isChat) unseen(parsed, repeat = if (private != null) SOON else REPEAT_WINDOW) else emptyList()
        if (raw.packageName in AppNames.whatsApp && new.isNotEmpty() && !replay) heard.merge(raw.packageName, new.size, Int::plus)

        if (private != null) {
            // It goes from the shade, so it has to be kept, even when the app sent no words.
            val wordless = parsed.kind != ConversationKind.MISSED_CALL && raw.messages.isEmpty() && parsed.messages.isEmpty()
            val fresh = when {
                !isChat -> unseen(parsed, listOfNotNull(plain(raw)))
                wordless -> unseen(parsed, listOf(ParsedMessage("New message", raw.postTime, parsed.sender)), SOON)
                else -> new
            }
            // A picked group's other messages are still his to hear and read; only hers are hidden.
            val split = match?.inGroup == true && isChat && raw.messages.isNotEmpty()
            val group = if (split) pickedGroup(parsed, contacts) else null
            // Off only for a while, it is heard of by nobody, but its part still waits in the Inbox.
            val waiting = if (split && group == null) off(parsed)?.takeIf { it.kind == ContactKind.GROUP && it.backAt != null } else null
            val filed = if (split) byWriter(private, group ?: waiting, fresh, parsed, contacts) else mapOf(private to fresh)
            val own = filed[private].orEmpty()
            val hers = match?.inGroup != true || raw.messages.isEmpty() || own.any { wrote(private, it, parsed) }
            var announce = isChat && own.isNotEmpty() && hers && !replay && firstToTell(private, raw, byLine = false)
            if (announce && posed) {
                // An app that isn't known to be theirs doesn't get to ring at will.
                val before = posedPings["${private.id}|${raw.packageName}"]
                announce = before == null || raw.postTime - before >= POSED_GAP
                if (announce) posedPings["${private.id}|${raw.packageName}"] = raw.postTime
            }
            return decision(
                reason = when (parsed.kind) {
                    ConversationKind.DIRECT -> "private-direct"
                    ConversationKind.GROUP -> "private-group"
                    ConversationKind.MISSED_CALL -> "private-missed-call"
                    else -> "private-activity"
                },
                shade = if (removable && !holdsOthers) Shade.CANCEL else Shade.KEEP,
                alert = if (announce) AlertKind.PRIVATE else AlertKind.NONE,
                banner = announce,
                store = StoreIn.VAULT,
                new = own,
                asides = (filed - private).map { (writer, messages) -> beside(parsed, writer, messages, settings, replay || writer == waiting, posed) },
            )
        }

        val popsUp = settings.skipBannerWhenAppPopsUp && raw.importance >= 4
        val mail = raw.packageName in AppNames.mail
        val worded = settings.guardOn && settings.words.isNotEmpty() && (mail || raw.packageName in AppNames.chat) &&
            !raw.isGroupSummary && parsed.kind != ConversationKind.MISSED_CALL
        fun says(text: String) = Words.hit(text, settings.words)
        val muted = Muted(parsed, contacts)
        /** Mail is asked for its sender and subject. Its body would hold his own name in every newsletter. A chat is asked only for what was written. */
        val subject = worded && mail && listOfNotNull(raw.title, raw.text).any(::says)
        fun hitIn(messages: List<ParsedMessage>) =
            if (!worded) null else if (mail) messages.lastOrNull().takeIf { subject } else messages.lastOrNull { says(it.text) && !muted.wrote(it) }

        if (match != null && isChat) {
            val inGroup = match.inGroup
            // Their groups don't count, but his words do, wherever they are written.
            val hit = if (inGroup && !match.contact.includeGroups) hitIn(new)?.takeIf { off(parsed) == null && !muted.whole } else null
            val announce = settings.guardOn && !replay && new.isNotEmpty() &&
                (!inGroup || match.contact.includeGroups || hit != null) && firstToTell(match.contact, raw, byLine = false)
            return decision(
                reason = when {
                    inGroup -> "picked-in-group"
                    parsed.kind == ConversationKind.GROUP -> "picked-group"
                    parsed.kind == ConversationKind.MISSED_CALL -> "picked-missed-call"
                    else -> "picked-direct"
                },
                alert = if (announce) AlertKind.PICKED else AlertKind.NONE,
                banner = announce && settings.bannersOn && !popsUp && (hit == null || !muted.named(hit)),
                store = StoreIn.INBOX,
                new = new,
                hit = hit,
            )
        }

        val off = if (isChat) off(parsed) else null
        if (off?.backAt != null) {
            if (new.isNotEmpty()) firstToTell(off, raw, byLine = false)
            val tuck = settings.guardOn && settings.way(raw.packageName) == AppWay.QUIET && removable && !(raw.isGroupSummary && hasChildren(raw, active))
            return decision("off-for-now", if (tuck) Shade.CANCEL else Shade.KEEP, store = StoreIn.INBOX, contact = off, new = new)
        }

        // The whole notification is asked, not only what is new: a repost must not be tucked away a moment later.
        val spoken = worded && if (mail) subject else isChat && parsed.messages.any { says(it.text) && !muted.wrote(it) }
        if (spoken && (if (isChat) off else off(parsed)) == null && !muted.whole) {
            // Only now is a mail that no chat app would call a message marked as seen, and from here it is always kept.
            val all = if (isChat) new else unseen(parsed, listOfNotNull(plain(raw)))
            val hit = hitIn(all)
            // What somebody private wrote in between doesn't go to the Inbox with it.
            val fresh = if (hit != null) all.filterNot(muted::private) else all
            var announce = hit != null && !replay
            if (announce && match == null) {
                val chat = conversation(parsed)
                val before = wordPings[chat]
                announce = before == null || raw.postTime - before >= PING_GAP
                if (announce) wordPings[chat] = raw.postTime
            }
            // An app that may sound does so as ever.
            val sounds = !replay && fresh.isNotEmpty() && raw.importance >= 3 &&
                (raw.packageName in settings.allowedPackages || settings.allowReminders && raw.category in reminderCategories)
            return decision(
                reason = "word",
                alert = if (announce || sounds) AlertKind.DEFAULT else AlertKind.NONE,
                banner = announce && settings.bannersOn && !popsUp && !muted.named(hit),
                // What comes after in the same unread chat is no more than it would have been.
                store = if (hit != null) StoreIn.INBOX else StoreIn.QUIET,
                contact = null,
                new = fresh,
                hit = hit,
            )
        }

        val reminder = settings.allowReminders && raw.category in reminderCategories
        if (raw.packageName in settings.allowedPackages || reminder) {
            val content = "default|${raw.key}" +
                if (raw.onlyAlertOnce) "" else "|${raw.title}|${raw.text}|${raw.textLines}"
            val changed = if (isChat) new.isNotEmpty() else deduper.isNew(content, raw.postTime, REPEAT_WINDOW)
            val ping = settings.guardOn && !replay && raw.importance >= 3 && changed && off == null
            return decision(
                reason = if (raw.packageName in settings.allowedPackages) "allowed" else "reminder",
                alert = if (ping) AlertKind.DEFAULT else AlertKind.NONE,
                contact = null,
            )
        }

        if (!settings.guardOn) return decision("guard-off", contact = null)

        // As with his words: never for somebody private, nor anybody he switched off.
        val silent by lazy { off(parsed) != null || muted.whole }
        if (raw.hidden) {
            val code = settings.codesThrough && raw.importance >= 3 && !silent
            val ping = code && !replay && deduper.isNew("hidden|${raw.key}", raw.postTime, REPOST_WINDOW)
            return decision(if (code) "through-code" else "hidden", alert = if (ping) AlertKind.DEFAULT else AlertKind.NONE, contact = null)
        }

        val heardNow = if (replay || !(settings.codesThrough || settings.urgentThrough) || silent) null
        else through.judge(parsed, parsed.messages.filterNot(muted::wrote), new.filterNot(muted::wrote), settings)
        val quiet = settings.way(raw.packageName) == AppWay.QUIET && removable && !(raw.isGroupSummary && hasChildren(raw, active))
        val stored = if (isChat || !quiet) new else unseen(parsed, listOfNotNull(plain(raw)))
        if (heardNow != null) {
            if (heardNow.reason == "through-urgent") urgentKeys.add(raw.key)
            gotThrough += raw.key
            if (gotThrough.size > KEPT) gotThrough.remove(gotThrough.first())
            return decision(
                heardNow.reason, alert = if (heardNow.ping) AlertKind.DEFAULT else AlertKind.NONE,
                store = StoreIn.QUIET, contact = null, new = stored,
            )
        }
        // A later look leaves in the shade what got through, also after a restart forgot it.
        fun heardBefore() = raw.key in gotThrough || settings.urgentThrough && raw.key in urgentKeys ||
            settings.codesThrough && raw.importance >= 3 && !silent && through.holdsCode(parsed, parsed.messages.filterNot(muted::wrote))
        if (quiet && !(replay && heardBefore())) {
            return decision("tucked", Shade.CANCEL, store = StoreIn.QUIET, contact = null, new = stored)
        }
        return decision("silenced", store = StoreIn.QUIET, contact = null, new = stored)
    }

    /** WhatsApp's line from somebody he didn't pick, taken from the shade: that they wrote is kept. */
    private fun tuckedLine(line: ParsedNotification, fresh: Boolean) = Decision(
        Shade.CANCEL, AlertKind.NONE, false, if (fresh) StoreIn.QUIET else StoreIn.NONE, null, line,
        if (fresh) line.messages else emptyList(), "summary-tucked",
    )

    /** What may be kept of [messages]. Without a list of its own, the words are the whole notification's. */
    private fun keepable(raw: RawNotification, messages: List<ParsedMessage>): List<ParsedMessage> =
        if (raw.messages.isEmpty()) emptyList() else NeverKeep.among(raw.messages.filter { it.sender != null }.map { ParsedMessage(it.text.orEmpty(), it.time, it.sender) }, raw.packageName)
            .let { held -> messages.filterNot { it in held } }

    /** [messages] without the codes and bank texts that somebody other than [contact] wrote. */
    private fun ofOthers(contact: Contact, parsed: ParsedNotification, messages: List<ParsedMessage>): List<ParsedMessage> {
        if (!NeverKeep.isIn(parsed.raw)) return messages
        val held = NeverKeep.among(messages, parsed.raw.packageName)
        return messages.filterNot { it in held && !wrote(contact, it, parsed) }
    }

    /**
     * Who each message of a hidden group is filed with: whoever private wrote it, else the picked group, else a picked
     * person whose groups count. What nobody here has a claim to stays with [first].
     */
    private fun byWriter(
        first: Contact,
        group: Contact?,
        messages: List<ParsedMessage>,
        parsed: ParsedNotification,
        contacts: List<Contact>,
    ): Map<Contact, List<ParsedMessage>> {
        val enabled = contacts.filter { it.enabled }
        // A chat that is private as a whole has no part for anybody else.
        val chats = enabled.filter { it.tier == Tier.PRIVATE && it.kind == ContactKind.GROUP }
        if (matcher.match(parsed, chats) != null) return mapOf(first to messages)
        val (private, picked) = enabled.filter { it.kind == ContactKind.PERSON && it.includeGroups }.partition { it.tier == Tier.PRIVATE }
        val hidden = private.sortedBy { it.id != first.id }
        return messages.groupBy { message ->
            hidden.firstOrNull { wrote(it, message, parsed) } ?: group
                ?: picked.firstOrNull { wrote(it, message, parsed) } ?: first
        }
    }

    private fun pickedGroup(parsed: ParsedNotification, contacts: List<Contact>): Contact? =
        matcher.match(parsed, contacts.filter { it.tier != Tier.PRIVATE })?.contact?.takeIf { it.kind == ContactKind.GROUP }

    /** Somebody else's part of a notification that is being hidden, with nothing of anybody else's left in it. */
    private fun beside(
        parsed: ParsedNotification,
        writer: Contact,
        messages: List<ParsedMessage>,
        settings: GuardSettings,
        quiet: Boolean,
        posed: Boolean,
    ): Decision {
        val raw = parsed.raw
        val senders = messages.mapNotNull { it.sender }.toSet()
        val names = senders.map { TextCleaner.key(it.name) }.toSet()
        val clean = raw.copy(
            title = null, bigTitle = null, text = null, bigText = null, subText = null, summaryText = null,
            textLines = emptyList(), extras = emptyMap(),
            messages = raw.messages.filter { it.sender in senders },
            people = raw.people.filter { TextCleaner.key(it.name) in names },
        )
        val hide = writer.tier == Tier.PRIVATE
        val announce = (hide || settings.guardOn) && !quiet && firstToTell(writer, raw, byLine = false)
        return Decision(
            shade = Shade.KEEP,
            alert = if (!announce) AlertKind.NONE else if (hide) AlertKind.PRIVATE else AlertKind.PICKED,
            // The app's own pop-up goes with the notification, so ours is the only banner.
            showBanner = announce && (hide || settings.bannersOn),
            storeIn = if (hide) StoreIn.VAULT else StoreIn.INBOX,
            contact = writer,
            parsed = parsed.copy(raw = clean, sender = messages.last().sender, messages = messages),
            newMessages = messages,
            reason = if (hide) "private-group" else if (writer.kind == ContactKind.GROUP) "picked-group" else "picked-in-group",
            posed = posed && hide,
        )
    }

    override fun leakingSummaries(active: List<RawNotification>, contacts: List<Contact>): List<String> =
        active.filter { raw ->
            val parsed = parser.parse(raw)
            // The line for all chats was judged when it came: what was left then is not about a private person.
            parsed.kind == ConversationKind.BUNDLE_SUMMARY && newest(raw) == null && raw.isClearable && !raw.isOngoing &&
                mentioned(parsed, contacts) != null && !hasOtherChildren(raw, active, contacts)
        }.map { it.key }

    override fun redactForLog(raw: RawNotification, contacts: List<Contact>): RawNotification =
        Redactor(emptyList()).withoutNumbers(redacted(raw, contacts))

    private fun redacted(raw: RawNotification, contacts: List<Contact>): RawNotification {
        val parsed = parser.parse(raw)
        val private = contacts.filter { it.enabled && it.tier == Tier.PRIVATE }
        val mentions = private.map { PrivateMentions(it, raw.packageName) }
        val line = if (parsed.kind == ConversationKind.BUNDLE_SUMMARY) newest(raw) else null
        val seen = line ?: parsed
        val whole = matcher.match(seen, contacts)?.contact?.tier == Tier.PRIVATE ||
            (line != null || parsed.kind != ConversationKind.BUNDLE_SUMMARY) && mentioned(parsed, contacts) != null
        val ids = private.flatMap { c -> c.handles.map { it.value } }.toSet()
        fun isHer(person: RawPerson) = person.key in ids || person.uri in ids || mentions.any { it.inText(person.name) || it.hasNumber(person) }
        // Under whatever name the app shows for them.
        val shown = (raw.people + raw.messages.mapNotNull { it.sender }).filter(::isHer).mapNotNull { it.name }.filter { it.length > 1 }
        return when {
            whole -> Redactor(mentions.flatMap { it.needles } + identifiers(seen)).all(raw)
            mentions.isEmpty() -> raw
            else -> Redactor(mentions.flatMap { it.needles } + shown).partial(
                raw,
                summary = parsed.kind == ConversationKind.BUNDLE_SUMMARY,
                isHer = ::isHer,
                namesHer = { value -> mentions.any { it.inText(value) } },
            )
        }
    }

    private fun identifiers(parsed: ParsedNotification): List<String> =
        (matcher.handlesFor(parsed).map { it.value } +
            listOfNotNull(parsed.raw.shortcutId, parsed.raw.tag, parsed.conversationName, parsed.sender?.name))
            .filter { it.length > 1 }

    /** A private contact named by a notification the matcher cannot attribute. */
    private fun mentioned(parsed: ParsedNotification, contacts: List<Contact>): Contact? {
        val raw = parsed.raw
        val summary = parsed.kind == ConversationKind.BUNDLE_SUMMARY
        if (!summary && (parsed.kind != ConversationKind.OTHER || raw.packageName !in AppNames.social)) return null
        return contacts.firstOrNull {
            if (!it.enabled || it.tier != Tier.PRIVATE) return@firstOrNull false
            val mentions = PrivateMentions(it, raw.packageName)
            if (summary) mentions.inSummary(raw) else mentions.asActor(raw)
        }
    }

    private fun sameBundle(a: RawNotification, b: RawNotification) =
        a.key != b.key && a.packageName == b.packageName && a.groupKey == b.groupKey

    private fun hasChildren(summary: RawNotification, active: List<RawNotification>) =
        active.any { !it.isGroupSummary && sameBundle(summary, it) }

    private fun hasOtherChildren(summary: RawNotification, active: List<RawNotification>, contacts: List<Contact>) =
        active.any { child ->
            if (child.isGroupSummary || !sameBundle(summary, child)) return@any false
            val parsed = parser.parse(child)
            matcher.match(parsed, contacts)?.contact?.tier != Tier.PRIVATE && mentioned(parsed, contacts) == null
        }

    private fun wrote(contact: Contact, message: ParsedMessage, parsed: ParsedNotification): Boolean {
        val own = parsed.raw.messages.filter { it.sender == message.sender }
        return matcher.match(parsed.copy(raw = parsed.raw.copy(messages = own), sender = message.sender), listOf(contact)) != null
    }

    /** Private people and whoever he switched off himself: their words never count, in whatever chat they write them. */
    private inner class Muted(private val parsed: ParsedNotification, contacts: List<Contact>) {
        private val raw = parsed.raw
        private val private = contacts.filter { it.tier == Tier.PRIVATE }.map(::heard)
        private val all = private + contacts.filter { it.tier == Tier.PICKED && !it.enabled }.map(::heard)
        /** Otherwise all there is to go by is whose chat it is, or who spoke last. */
        private val signed = parsed.kind == ConversationKind.GROUP && raw.messages.isNotEmpty()

        private fun heard(contact: Contact) = contact.copy(enabled = true, includeGroups = true)

        /** Nothing here may count, whoever wrote which line of it. */
        val whole by lazy {
            all.isNotEmpty() && (!signed && matcher.match(parsed, all) != null ||
                raw.packageName in AppNames.mail && private.any { PrivateMentions(it, raw.packageName).asActor(raw) })
        }

        fun wrote(message: ParsedMessage) = signed && all.any { wrote(it, message, parsed) }
        fun private(message: ParsedMessage) = signed && private.any { wrote(it, message, parsed) }

        /** A stranger names somebody private. */
        fun named(message: ParsedMessage?) = private.any { c ->
            PrivateMentions(c, raw.packageName).let { m -> listOf(message?.text, message?.sender?.name, parsed.conversationName, raw.title).any(m::inText) }
        }
    }

    private fun plain(raw: RawNotification): ParsedMessage? =
        (raw.bigText ?: raw.text ?: raw.title)?.let { ParsedMessage(it, raw.postTime, null) }

    private fun conversation(parsed: ParsedNotification): String = "${parsed.raw.packageName}|" +
        (parsed.raw.shortcutId ?: parsed.conversationName?.let(TextCleaner::key) ?: parsed.raw.key)

    private fun unseen(
        parsed: ParsedNotification,
        messages: List<ParsedMessage> = parsed.messages,
        repeat: Long = REPEAT_WINDOW,
    ): List<ParsedMessage> {
        val raw = parsed.raw
        val conversation = conversation(parsed)
        return messages.filter {
            // Without MessagingStyle the only clock is the post time, which every repost changes.
            if (raw.messages.isEmpty()) {
                val window = if (raw.onlyAlertOnce) repeat else REPOST_WINDOW
                return@filter deduper.isNew("$conversation|${it.text}", raw.postTime, window)
            }
            val newTime = deduper.isNew("$conversation|${it.sender?.name}|${it.time}")
            // Whoever wrote it, by what stays when their name changes: two people can say the same at once.
            val writer = it.sender?.run { key ?: uri ?: name }
            val newText = deduper.isNew("$conversation|${it.time}|$writer|${it.text}")
            // Deleting a message rewrites it in place; that is not a new one.
            newText && (newTime || !deleted.containsMatchIn(it.text))
        }
    }

    private companion object {
        val lineCount = Regex("^(\\d+) (?:new )?messages?(?: from \\d+ chats)?$", RegexOption.IGNORE_CASE)
        const val AFRESH = 60_000L
        const val SOON = 60_000L
        /** One chat of people he didn't pick pings for his words no more often than this. */
        const val PING_GAP = 5 * 60_000L
        const val POSED_GAP = 60_000L
        const val KEPT = 200
        val reminderCategories = setOf("alarm", "reminder", "event")
        const val REPEAT_WINDOW = 10 * 60 * 1000L
        /** Apps re-post the same content within moments, e.g. once the contact photo loads. */
        const val REPOST_WINDOW = 3000L
        val deleted = Regex("this message was deleted", RegexOption.IGNORE_CASE)
    }
}
