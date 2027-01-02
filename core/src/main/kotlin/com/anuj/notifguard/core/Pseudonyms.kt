package com.anuj.notifguard.core

import java.text.Normalizer
import java.util.Locale

/**
 * Stands a made-up token in for every name, number, id and word, so that a notification can be shared and still be
 * decided the same way. The same value always gives the same token, of the same length and shape. Only what the
 * app itself reads as wording ("Missed voice call", "3 new messages", package names) is left as it is.
 *
 * @param hash a keyed hash in hex. Without its key a token can't be traced back to what it stands for.
 */
class Pseudonyms(private val hash: (String) -> String) {
    private val cache = HashMap<String, String>()

    private fun bytes(value: String, length: Int): IntArray {
        val hex = StringBuilder()
        var round = 0
        while (hex.length < length * 2) hex.append(hash("test:${round++}:$value"))
        return IntArray(length) { hex.substring(it * 2, it * 2 + 2).toInt(16) }
    }

    private fun word(value: String): String {
        val normal = Normalizer.normalize(value, Normalizer.Form.NFKC)
        val points = normal.codePoints().toArray()
        val lower = normal.uppercase(Locale.ROOT).lowercase(Locale.ROOT)
        val token = cache.getOrPut("w:$lower") {
            val random = bytes("w:$lower", points.size)
            val made = IntArray(points.size) { standIn(points[it], random[it]) }
            // A single letter can land on itself.
            if (String(made, 0, made.size).equals(lower, ignoreCase = true)) made[0] = standIn(points[0], random[0] + 1)
            String(made, 0, made.size)
        }
        val made = token.codePoints().toArray()
        for (i in made.indices) {
            if (i < points.size && Character.isUpperCase(points[i])) made[i] = Character.toUpperCase(made[i])
        }
        return String(made, 0, made.size)
    }

    /** A letter of the same script, so right-to-left text stays right-to-left; a digit for a digit. */
    private fun standIn(point: Int, random: Int): Int {
        if (Character.isDigit(point)) return '0'.code + random % 10
        val (first, count) = when (Character.UnicodeScript.of(point)) {
            Character.UnicodeScript.ARABIC -> 0x0628 to 19
            Character.UnicodeScript.HEBREW -> 0x05D0 to 27
            Character.UnicodeScript.DEVANAGARI -> 0x0915 to 37
            Character.UnicodeScript.CYRILLIC -> 0x0430 to 32
            Character.UnicodeScript.HAN -> 0x4E00 to 500
            else -> 'a'.code to 26
        }
        return first + random % count
    }

    /**
     * Digit by digit from the end, each shifted by what the digits after it say. Numbers that end alike therefore
     * get tokens that end alike, so a number written with and without its country code still matches.
     */
    private fun number(value: String): String {
        val out = value.toCharArray()
        var after = ""
        for (i in out.indices.reversed()) {
            val digit = Character.digit(out[i], 10)
            if (digit < 0) continue
            val shift = cache.getOrPut("n:$after") { bytes("n:$after", 1)[0].toString() }.toInt()
            out[i] = '0' + (digit + shift) % 10
            after = "$digit$after"
        }
        return String(out)
    }

    private fun swap(value: String, kept: List<Regex>, numbers: Regex, keeps: (String) -> Boolean): String {
        val keep = BooleanArray(value.length)
        kept.forEach { pattern -> pattern.findAll(value).forEach { m -> for (i in m.range) keep[i] = true } }
        val long = numbers.findAll(value).filter { m -> m.range.none { keep[it] } }.associateBy { it.range.first }
        val words = wordPattern.findAll(value).associateBy { it.range.first }
        val out = StringBuilder()
        var i = 0
        while (i < value.length) {
            val found = long[i]?.let { it to number(it.value) }
                ?: words[i]?.takeIf { !keep[i] }?.let { it to if (keeps(it.value)) it.value else word(it.value) }
            if (found != null) {
                out.append(found.second)
                i = found.first.range.last + 1
                continue
            }
            val point = value.codePointAt(i)
            if (!keep[i] && point >= 0x2300 && Character.getType(point) == Character.OTHER_SYMBOL.toInt()) {
                out.appendCodePoint(symbols[bytes("s:$point", 1)[0] % symbols.size])
            } else {
                out.appendCodePoint(point)
            }
            i += Character.charCount(point)
        }
        return out.toString()
    }

    private fun text(value: String, extra: List<Regex> = emptyList()): String =
        swap(value, wording + extra, writtenNumber) { false }

    /** Keys, tags and links: their fixed parts stay. [short] also keeps small numbers, which are the app's own. */
    private fun id(value: String, packageName: String, short: Boolean = false): String =
        swap(value, listOf(Regex(Regex.escape(packageName))), plainNumber) {
            it.lowercase(Locale.ROOT) in fixed || short && it.length < 7 && it.all(Char::isDigit)
        }

    /** [readAs] is wording that must stay too, because something switched on reads it. */
    fun raw(raw: RawNotification, readAs: List<Regex> = emptyList()): RawNotification {
        val app = raw.packageName
        val parsed = DefaultNotificationParser().parse(raw)
        // What follows a name decides whether a summary or a piece of activity is about them.
        val acted = parsed.kind == ConversationKind.BUNDLE_SUMMARY || parsed.kind == ConversationKind.OTHER ||
            parsed.kind == ConversationKind.MISSED_CALL || isAppTitle(app, raw.title)
        val extra = readAs + if (acted) listOf(verbs) else emptyList()
        fun shown(value: String?) = value?.let { if (isAppTitle(app, it)) it else text(it, extra) }
        fun person(p: RawPerson) = RawPerson(
            p.name?.let(::text), p.key?.let { id(it, app) }, p.uri?.let { id(it, app) }, p.phones.map(::text),
        )
        return raw.copy(
            key = id(raw.key, app, short = true),
            tag = raw.tag?.let { id(it, app) },
            groupKey = raw.groupKey?.let { id(it, app, short = true) },
            channelId = raw.channelId?.let { id(it, app, short = true) },
            shortcutId = raw.shortcutId?.let { id(it, app) },
            title = shown(raw.title),
            bigTitle = shown(raw.bigTitle),
            text = shown(raw.text),
            bigText = shown(raw.bigText),
            subText = shown(raw.subText),
            summaryText = shown(raw.summaryText),
            textLines = raw.textLines.map { text(it, extra) },
            conversationTitle = shown(raw.conversationTitle),
            selfName = raw.selfName?.let(::text),
            messages = raw.messages.map { m -> RawMessage(m.text?.let { text(it, readAs) }, m.time, m.sender?.let(::person)) },
            people = raw.people.map(::person),
            extras = raw.extras.mapValues { if (it.value == "true" || it.value == "false") it.value else text(it.value) },
        )
    }

    /** Only what the engine reads; the symbol and looks are left out. And which sound is theirs, but not the name of a file. */
    fun contact(contact: Contact) = Contact(
        id = contact.id,
        name = text(contact.name),
        kind = contact.kind,
        tier = contact.tier,
        enabled = contact.enabled,
        includeGroups = contact.includeGroups,
        handles = contact.handles.map {
            val value = when (it.type) {
                HandleType.NAME, HandleType.USERNAME, HandleType.PHONE -> text(it.value)
                else -> id(it.value, it.packageName.orEmpty().ifEmpty { "-" })
            }
            it.copy(value = value)
        },
        sound = contact.sound,
        vibration = contact.vibration,
        privateSound = contact.privateSound,
    )

    fun sample(
        raw: RawNotification,
        contacts: List<Contact>,
        settings: GuardSettings,
        replay: Boolean,
        active: List<RawNotification>,
        expect: Expect,
        told: String,
    ): Sample {
        val readAs = if (settings.codesThrough) listOf(codeWords) else emptyList()
        val made = raw(raw, readAs)
        val parsed = DefaultNotificationParser().parse(made)
        val parts = told.split(". ").filter { it.isNotEmpty() }
        val known = expect.contact?.let { name -> contacts.firstOrNull { it.name == name } }
        return Sample(
            expectKind = parsed.kind.name,
            expectName = parsed.conversationName,
            decision = parts.firstOrNull(),
            steps = parts.drop(1),
            raw = made,
            cases = listOf(
                Case(
                    contacts = contacts.map(::contact),
                    // Where the other apps go says nothing about this one.
                    settings = settings.copy(
                        allowedPackages = settings.allowedPackages.filter { it == raw.packageName }.toSet(),
                        appModes = settings.appModes.filterKeys { it == raw.packageName },
                        // His own words can be a name, and nothing made up would stand in for them.
                        words = emptyList(),
                        answers = emptyList(),
                    ),
                    replay = replay,
                    active = active.map { raw(it) },
                    expect = expect.copy(contact = known?.let { text(it.name) }),
                ),
            ),
        )
    }

    private fun isAppTitle(packageName: String, title: String?): Boolean {
        val shown = TextCleaner.display(title)
        return shown.equals(AppNames.label(packageName), ignoreCase = true) ||
            packageName in AppNames.whatsApp && shown.equals("WhatsApp", ignoreCase = true)
    }

    private companion object {
        // Variation selectors are marks too, but belong to the emoji before them.
        val wordPattern = Regex("[\\p{L}\\p{M}\\p{N}&&[^\\uFE00-\\uFE0F]]+")
        val plainNumber = Regex("\\d{7,}")
        val writtenNumber = Regex("\\d(?:[ ()\\-.]{0,2}\\d){6,}")
        val symbols = intArrayOf(0x2B50, 0x1F319, 0x1F340, 0x1F388, 0x1F41A, 0x1F98A, 0x1F33B, 0x1F353, 0x26F5, 0x1F3B2)

        /** The wording the parser and the engine act on. */
        val wording = listOf(
            "\\(\\s*\\d+\\s*(?:new\\s+)?(?:messages?|msgs?)\\s*\\)",
            "^\\s*\\d+ (?:new )?messages?(?: from \\d+ chats)?\\s*$",
            "(?:(?<!\\d)\\d+\\s+)?missed\\s+(?:(?:group\\s+)?(?:voice|video|audio)\\s+)?calls?(?:\\s*\\(\\d+\\))?(?:\\s+from\\b)?",
            "^\\W*(?:(?:incoming|ongoing)\\s+)?(?:(?:group\\s+)?(?:voice|video|audio)\\s+)?call(?:ing)?\\W*$",
            "^(?:incoming|ringing)\\W*$",
            "checking for (?:new )?messages|whatsapp web is|you may have new messages",
            "backup (?:in progress|paused|complete|failed)|backing up|restoring (?:media|messages)",
            "liked your|commented on|commented:|started following|requested to follow|accepted your follow",
            "mentioned you in a (?:comment|post)|tagged you|added to (?:their|your) story|just posted|is live now",
            "this message was deleted",
            "\\b(?:snap|chat|message|photo|call)s? from\\b|^from\\b",
            "[,·•]\\s*(?:mobile|home|work|other|main)$",
            "\\(\\d+\\)$",
        ).map { Regex(it, RegexOption.IGNORE_CASE) }

        val codeWords = Regex("\\b(?:otp|passcode|verification|one[- ]?time|code|pin|off|discount|cashback|coupon|promo|sale)\\b", RegexOption.IGNORE_CASE)

        val verbs = Regex(
            "(?<=\\s)(?:and|sent|reacted|liked|mentioned|replied|shared|started|wants|requested|tagged|added|" +
                "commented|posted|followed|just|recently|invited|accepted|is (?:typing|live|calling|now|going))\\b",
            RegexOption.IGNORE_CASE,
        )

        val fixed = setOf(
            "direct", "thread", "shortcut", "id", "ndid", "lid", "g", "s", "us", "net", "whatsapp", "content", "tel",
            "com", "android", "contacts", "lookup", "msg", "chat", "chats", "group", "individual", "defaults", "silent",
            "notification", "notifications", "summary", "null", "ig", "call", "calls", "message", "messages",
            "like", "likes", "comment", "comments", "follow", "follows", "followers", "post", "posts", "story",
            "stories", "live", "reel", "reels",
        )
    }
}
