package com.anuj.notifguard.core

/** What is kept when WhatsApp only says that someone wrote. */
const val WORDLESS = "New message. WhatsApp didn't say what."

class DefaultGuardEngine(
    private val parser: NotificationParser = DefaultNotificationParser(),
    private val matcher: IdentityMatcher = DefaultIdentityMatcher(),
    private val deduper: MessageDeduper = MessageDeduper(),
) : GuardEngine {

    private class Told(val count: Int, val at: Long, val who: Any?)
    private class Announced(val at: Long, val byLine: Boolean, var twin: Boolean = false)

    /** WhatsApp's one line for all unread chats, as last posted, by app. */
    private val told = HashMap<String, Told>()
    private val announced = HashMap<Long, Announced>()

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
    private fun grew(raw: RawNotification): Boolean {
        val now = count(raw) ?: return false
        val who = raw.people.singleOrNull()?.let { it.uri ?: it.key ?: it.name } ?: raw.shortcutId
        val before = told.put(raw.packageName, Told(now, raw.postTime, who)) ?: return true
        // As many or fewer after a while, or as many from someone else: he read them since and it started again.
        return now > before.count || raw.postTime - before.at > AFRESH || now == before.count && who != before.who
    }

    /** False when the same message was just announced from its other notification, the chat's own or the line. */
    private fun firstToTell(contact: Contact, raw: RawNotification, byLine: Boolean): Boolean {
        val last = announced[contact.id]
        if (last != null && last.byLine != byLine && !last.twin && raw.postTime - last.at < REPOST_WINDOW) {
            // Each has one twin. Another one is another message.
            last.twin = true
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
        val private = match?.contact?.takeIf { it.tier == Tier.PRIVATE } ?: mentioned(parsed, contacts)
        val removable = raw.isClearable && !raw.isOngoing && parsed.kind != ConversationKind.INCOMING_CALL

        fun decision(
            reason: String,
            shade: Shade = Shade.KEEP,
            alert: AlertKind = AlertKind.NONE,
            banner: Boolean = false,
            store: StoreIn = StoreIn.NONE,
            contact: Contact? = private ?: match?.contact,
            new: List<ParsedMessage> = emptyList(),
        ) = Decision(shade, alert, banner, if (new.isEmpty()) StoreIn.NONE else store, contact, parsed, new, reason)

        if (parsed.kind == ConversationKind.INCOMING_CALL) return decision("call")
        if (raw.isOngoing) return decision("ongoing")

        // Cancelling a summary takes its children with it.
        val holdsOthers = raw.isGroupSummary && hasOtherChildren(raw, active, contacts)

        val newest = if (parsed.kind == ConversationKind.BUNDLE_SUMMARY) newest(raw) else null
        val grew = newest != null && grew(raw)
        val whose = newest?.let { matcher.match(it, contacts) }
        // Writing in a group isn't writing to him, unless their groups count too.
        val named = private?.takeIf { newest?.kind != ConversationKind.GROUP || it.includeGroups }
        if (newest != null && whose == null && named == null && private != null) return decision("summary", contact = null)
        if (newest != null && (whose != null || named != null)) {
            val contact = if (whose?.contact?.tier == Tier.PRIVATE) whose.contact else named ?: whose!!.contact
            val hide = contact.tier == Tier.PRIVATE
            val muted = whose?.inGroup == true && !contact.includeGroups
            val fresh = grew && (hide || !muted) && firstToTell(contact, raw, byLine = true)
            val announce = fresh && !replay && (hide || settings.guardOn)
            return Decision(
                shade = if (hide && removable) Shade.CANCEL else Shade.KEEP,
                alert = if (!announce) AlertKind.NONE else if (hide) AlertKind.PRIVATE else AlertKind.PICKED,
                showBanner = announce && (hide || settings.bannersOn && !(settings.skipBannerWhenAppPopsUp && raw.importance >= 4)),
                storeIn = if (!fresh) StoreIn.NONE else if (hide) StoreIn.VAULT else StoreIn.INBOX,
                contact = contact,
                parsed = newest,
                newMessages = if (fresh) newest.messages else emptyList(),
                reason = if (hide) "private-line" else "picked-line",
            )
        }

        if (parsed.kind == ConversationKind.BUNDLE_SUMMARY) {
            val pickedNamed = contacts.any {
                it.enabled && it.tier == Tier.PICKED && PrivateMentions(it, raw.packageName).inSummary(raw)
            }
            return when {
                private != null && removable && !holdsOthers -> decision("private-summary", Shade.CANCEL)
                private != null -> decision("summary-kept")
                settings.guardOn && settings.othersMode == OthersMode.TUCK_AWAY && removable && !pickedNamed &&
                    raw.packageName !in settings.allowedPackages && !hasChildren(raw, active) ->
                    decision("summary-tucked", Shade.CANCEL)
                else -> decision("summary")
            }
        }

        val isChat = parsed.kind != ConversationKind.OTHER
        // A private one is gone from the shade, so the same words again a while later must not be lost.
        val new = if (isChat) unseen(parsed, repeat = if (private != null) SOON else REPEAT_WINDOW) else emptyList()

        if (private != null) {
            // It goes from the shade, so it has to be kept, even when the app sent no words.
            val wordless = parsed.kind != ConversationKind.MISSED_CALL && raw.messages.isEmpty() && parsed.messages.isEmpty()
            val fresh = when {
                !isChat -> unseen(parsed, listOfNotNull(plain(raw)))
                wordless -> unseen(parsed, listOf(ParsedMessage("New message", raw.postTime, parsed.sender)), SOON)
                else -> new
            }
            val hers = match?.inGroup != true || raw.messages.isEmpty() || fresh.any { wrote(private, it, parsed) }
            val announce = isChat && fresh.isNotEmpty() && hers && !replay && firstToTell(private, raw, byLine = false)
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
                new = fresh,
            )
        }

        if (match != null && isChat) {
            val inGroup = match.inGroup
            val announce = settings.guardOn && !replay && new.isNotEmpty() &&
                (!inGroup || match.contact.includeGroups) && firstToTell(match.contact, raw, byLine = false)
            val popsUp = settings.skipBannerWhenAppPopsUp && raw.importance >= 4
            return decision(
                reason = when {
                    inGroup -> "picked-in-group"
                    parsed.kind == ConversationKind.GROUP -> "picked-group"
                    parsed.kind == ConversationKind.MISSED_CALL -> "picked-missed-call"
                    else -> "picked-direct"
                },
                alert = if (announce) AlertKind.PICKED else AlertKind.NONE,
                banner = announce && settings.bannersOn && !popsUp,
                store = StoreIn.INBOX,
                new = new,
            )
        }

        val reminder = settings.allowReminders && raw.category in reminderCategories
        if (raw.packageName in settings.allowedPackages || reminder) {
            val content = "default|${raw.key}" +
                if (raw.onlyAlertOnce) "" else "|${raw.title}|${raw.text}|${raw.textLines}"
            val changed = if (isChat) new.isNotEmpty() else deduper.isNew(content, raw.postTime, REPEAT_WINDOW)
            val ping = settings.guardOn && !replay && raw.importance >= 3 && changed
            return decision(
                reason = if (raw.packageName in settings.allowedPackages) "allowed" else "reminder",
                alert = if (ping) AlertKind.DEFAULT else AlertKind.NONE,
                contact = null,
            )
        }

        if (!settings.guardOn) return decision("guard-off", contact = null)

        if (settings.othersMode == OthersMode.TUCK_AWAY && removable && !(raw.isGroupSummary && hasChildren(raw, active))) {
            return decision(
                "tucked", Shade.CANCEL, store = StoreIn.QUIET, contact = null,
                new = if (isChat) new else unseen(parsed, listOfNotNull(plain(raw))),
            )
        }
        return decision("silenced", store = StoreIn.QUIET, contact = null, new = new)
    }

    override fun leakingSummaries(active: List<RawNotification>, contacts: List<Contact>): List<String> =
        active.filter { raw ->
            val parsed = parser.parse(raw)
            parsed.kind == ConversationKind.BUNDLE_SUMMARY && raw.isClearable && !raw.isOngoing &&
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

    private fun plain(raw: RawNotification): ParsedMessage? =
        (raw.bigText ?: raw.text ?: raw.title)?.let { ParsedMessage(it, raw.postTime, null) }

    private fun unseen(
        parsed: ParsedNotification,
        messages: List<ParsedMessage> = parsed.messages,
        repeat: Long = REPEAT_WINDOW,
    ): List<ParsedMessage> {
        val raw = parsed.raw
        val conversation = "${raw.packageName}|" +
            (raw.shortcutId ?: parsed.conversationName?.let(TextCleaner::key) ?: raw.key)
        return messages.filter {
            // Without MessagingStyle the only clock is the post time, which every repost changes.
            if (raw.messages.isEmpty()) {
                val window = if (raw.onlyAlertOnce) repeat else REPOST_WINDOW
                return@filter deduper.isNew("$conversation|${it.text}", raw.postTime, window)
            }
            val newTime = deduper.isNew("$conversation|${it.sender?.name}|${it.time}")
            val newText = deduper.isNew("$conversation|${it.time}|${it.text}")
            // Deleting a message rewrites it in place; that is not a new one.
            newText && (newTime || !deleted.containsMatchIn(it.text))
        }
    }

    private companion object {
        val lineCount = Regex("^(\\d+) (?:new )?messages?(?: from \\d+ chats)?$", RegexOption.IGNORE_CASE)
        const val AFRESH = 60_000L
        const val SOON = 60_000L
        val reminderCategories = setOf("alarm", "reminder", "event")
        const val REPEAT_WINDOW = 10 * 60 * 1000L
        /** Apps re-post the same content within moments, e.g. once the contact photo loads. */
        const val REPOST_WINDOW = 3000L
        val deleted = Regex("this message was deleted", RegexOption.IGNORE_CASE)
    }
}
