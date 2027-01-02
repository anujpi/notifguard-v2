package com.anuj.notifguard.service

import android.app.Notification
import android.app.Person
import android.content.res.Resources
import android.os.LocaleList
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Bundle
import android.service.notification.StatusBarNotification
import com.anuj.notifguard.core.RawMessage
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.RawPerson
import com.anuj.notifguard.core.TextCleaner

/** Copies a status bar notification into plain data. Other apps write the extras, so nothing is trusted. */
object RawExtractor {
    private const val LINES = 50
    private const val MESSAGES = 100
    /** All the messages of one notification together. Chat apps send a couple of dozen short ones. */
    private const val WORDS = 40_000
    private const val PEOPLE = 100
    private const val EXTRAS = 50

    private val read = setOf(
        Notification.EXTRA_TITLE, Notification.EXTRA_TITLE_BIG, Notification.EXTRA_TEXT,
        Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT, Notification.EXTRA_SUMMARY_TEXT,
        Notification.EXTRA_TEXT_LINES, Notification.EXTRA_CONVERSATION_TITLE,
        Notification.EXTRA_IS_GROUP_CONVERSATION, Notification.EXTRA_MESSAGES,
        Notification.EXTRA_HISTORIC_MESSAGES, Notification.EXTRA_PEOPLE_LIST, Notification.EXTRA_TEMPLATE,
    )

    /** By the phone's languages: looking a system text up by its name is too slow to do for every notification. */
    @Volatile private var redacted: Pair<LocaleList, String?>? = null

    /** What Android 15 puts in place of words it holds back from listeners, in the phone's language. Null before that. */
    private fun redactedText(): String? = runCatching {
        val system = Resources.getSystem()
        val languages = system.configuration.locales
        redacted?.takeIf { it.first == languages }?.let { return it.second }
        system.getIdentifier("redacted_notification_message", "string", "android").takeIf { it != 0 }?.let(system::getString)
            .also { redacted = languages to it }
    }.getOrNull()

    /** [rankedShortcutId] is the conversation shortcut Android ranked it under, for apps that omit it. */
    fun extract(
        sbn: StatusBarNotification,
        importance: Int = 3,
        rankedShortcutId: String? = null,
        redacted: String? = redactedText(),
        doubted: Boolean = false,
    ): RawNotification {
        val n = sbn.notification
        val extras = n.extras ?: Bundle()
        fun <T> safe(block: () -> T?): T? = try {
            block()
        } catch (_: Throwable) {
            null
        }
        fun name(key: String) = safe { extras.getCharSequence(key)?.clip() }
        fun words(key: String) = safe { extras.getCharSequence(key)?.clip(TextCleaner.TEXT) }

        val self = safe {
            @Suppress("DEPRECATION")
            extras.getParcelable<Person>(Notification.EXTRA_MESSAGING_PERSON)
        }
        val selfName = safe { self?.name?.clip() } ?: name(Notification.EXTRA_SELF_DISPLAY_NAME)

        @Suppress("DEPRECATION")
        fun messages(key: String): List<RawMessage> = safe { extras.getParcelableArray(key) }
            .orEmpty()
            .let { it.copyOfRange((it.size - MESSAGES).coerceAtLeast(0), it.size) }
            .mapNotNull { item -> safe { message(item as Bundle, self) } }

        val people = safe {
            @Suppress("DEPRECATION")
            extras.getParcelableArrayList<Person>(Notification.EXTRA_PEOPLE_LIST)
        }.orEmpty().take(PEOPLE).mapNotNull { safe { person(it) } }.ifEmpty {
            @Suppress("DEPRECATION")
            safe { extras.getStringArray(Notification.EXTRA_PEOPLE) }.orEmpty()
                .take(PEOPLE).filterNotNull().map { RawPerson(uri = it.clip()) }
        }

        val all = (messages(Notification.EXTRA_HISTORIC_MESSAGES) + messages(Notification.EXTRA_MESSAGES)).takeLast(MESSAGES)
        // Anybody can write what Android writes in place of words it holds back. Android does it to the whole notification.
        val held = redacted != null && all.isNotEmpty() && all.all { it.text == null || it.text == redacted } && all.any { it.text != null }
        val kept = within(if (held || redacted == null) all else all.filterNot { it.text == redacted })
        val raw = RawNotification(
            // The keys stay whole: Android takes a notification down by its exact one.
            key = sbn.key,
            packageName = sbn.packageName,
            id = sbn.id,
            tag = sbn.tag?.clip(),
            postTime = sbn.postTime,
            category = n.category?.clip(),
            channelId = safe { n.channelId?.clip() },
            groupKey = sbn.groupKey,
            isGroupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            isOngoing = n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0,
            isClearable = sbn.isClearable,
            onlyAlertOnce = n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0,
            importance = importance,
            template = name(Notification.EXTRA_TEMPLATE)?.substringAfterLast('$')?.substringAfterLast('.'),
            title = name(Notification.EXTRA_TITLE),
            bigTitle = name(Notification.EXTRA_TITLE_BIG),
            text = words(Notification.EXTRA_TEXT),
            bigText = words(Notification.EXTRA_BIG_TEXT),
            subText = name(Notification.EXTRA_SUB_TEXT),
            summaryText = name(Notification.EXTRA_SUMMARY_TEXT),
            textLines = safe { extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES) }.orEmpty()
                .take(LINES).mapNotNull { it?.clip() },
            conversationTitle = name(Notification.EXTRA_CONVERSATION_TITLE),
            isGroupConversation = safe { extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) } == true,
            messages = kept.first,
            cut = kept.second,
            doubted = doubted,
            people = people,
            selfName = selfName,
            shortcutId = (safe { n.shortcutId } ?: rankedShortcutId)?.clip(),
            extras = safe { extras.keySet().toList() }.orEmpty()
                .filterNot { it in read }
                .sorted()
                .take(EXTRAS)
                .mapNotNull { key ->
                    @Suppress("DEPRECATION")
                    val value = safe { describe(extras.get(key), 0) }
                    value?.let { key.clip() to it.clip() }
                }
                .toMap(),
        )
        val hidden = held || redacted != null && all.isEmpty() && redacted in listOf(raw.title, raw.text, raw.bigText)
        return if (hidden) raw.copy(hidden = true) else raw
    }

    /** [messages] with no more than [WORDS] characters, and whether any lost theirs. The newest keep them, and who wrote stays on all. */
    private fun within(messages: List<RawMessage>): Pair<List<RawMessage>, Boolean> {
        var left = WORDS
        var cut = false
        val kept = messages.asReversed().map {
            left -= it.text?.length ?: 0
            if (left >= 0 || it.text.isNullOrEmpty()) it else it.copy(text = null).also { cut = true }
        }
        return kept.asReversed() to cut
    }

    private fun message(bundle: Bundle, self: Person?): RawMessage {
        @Suppress("DEPRECATION")
        val person = bundle.getParcelable<Person>("sender_person")
        val legacy = bundle.getCharSequence("sender")?.clip()
        val sender = when {
            person != null -> person(person).takeUnless { isSelf(person, self) }
            !legacy.isNullOrEmpty() && legacy != self?.name?.clip() -> RawPerson(legacy)
            else -> null
        }
        return RawMessage(bundle.getCharSequence("text")?.clip(TextCleaner.TEXT), bundle.getLong("time"), sender)
    }

    private fun isSelf(person: Person, self: Person?): Boolean {
        if (self == null) return false
        if (person.key != null && self.key != null) return person.key == self.key
        return person.name?.toString() == self.name?.toString() && person.uri == self.uri
    }

    private fun person(person: Person) = RawPerson(person.name?.clip(), person.key?.clip(), person.uri?.clip())

    /** No more than [limit] characters, and no control characters but new lines and tabs. */
    private fun CharSequence.clip(limit: Int = TextCleaner.NAME): String = TextCleaner.clip(this, limit)

    /** Readable form of an extra, or null for pictures. */
    private fun describe(value: Any?, depth: Int): String? = when {
        value == null || value is Bitmap || value is Icon || value is ByteArray || depth > 3 -> null
        value is CharSequence -> value.clip()
        value is Number || value is Boolean -> value.toString()
        value is Bundle -> value.keySet().sorted().take(20).mapNotNull { key ->
            @Suppress("DEPRECATION")
            describe(value.get(key), depth + 1)?.let { "${key.clip()}=$it" }
        }.joinToString(prefix = "{", postfix = "}")
        value is Array<*> -> value.take(20).mapNotNull { describe(it, depth + 1) }.toString()
        value is Iterable<*> -> value.take(20).mapNotNull { describe(it, depth + 1) }.toString()
        value is Person -> value.name?.clip() ?: value.key?.clip()
        value is IntArray -> value.take(20).toString()
        value is LongArray -> value.take(20).toString()
        else -> "<${value.javaClass.simpleName}>"
    }
}
