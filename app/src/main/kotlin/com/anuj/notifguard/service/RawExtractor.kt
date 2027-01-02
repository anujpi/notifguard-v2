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

/** Copies a status bar notification into plain data. Other apps write the extras, so nothing is trusted. */
object RawExtractor {
    private const val LIMIT = 500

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
    ): RawNotification {
        val n = sbn.notification
        val extras = n.extras ?: Bundle()
        fun <T> safe(block: () -> T?): T? = try {
            block()
        } catch (_: Throwable) {
            null
        }
        fun text(key: String) = safe { extras.getCharSequence(key)?.toString() }

        val self = safe {
            @Suppress("DEPRECATION")
            extras.getParcelable<Person>(Notification.EXTRA_MESSAGING_PERSON)
        }
        val selfName = safe { self?.name?.toString() } ?: text(Notification.EXTRA_SELF_DISPLAY_NAME)

        @Suppress("DEPRECATION")
        fun messages(key: String): List<RawMessage> = safe { extras.getParcelableArray(key) }
            .orEmpty()
            .mapNotNull { item -> safe { message(item as Bundle, self) } }

        val people = safe {
            @Suppress("DEPRECATION")
            extras.getParcelableArrayList<Person>(Notification.EXTRA_PEOPLE_LIST)
        }.orEmpty().mapNotNull { safe { person(it) } }.ifEmpty {
            @Suppress("DEPRECATION")
            safe { extras.getStringArray(Notification.EXTRA_PEOPLE) }.orEmpty()
                .filterNotNull().map { RawPerson(uri = it) }
        }

        val raw = RawNotification(
            key = sbn.key,
            packageName = sbn.packageName,
            id = sbn.id,
            tag = sbn.tag,
            postTime = sbn.postTime,
            category = n.category,
            channelId = safe { n.channelId },
            groupKey = sbn.groupKey,
            isGroupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            isOngoing = n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0,
            isClearable = sbn.isClearable,
            onlyAlertOnce = n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0,
            importance = importance,
            template = text(Notification.EXTRA_TEMPLATE)?.substringAfterLast('$')?.substringAfterLast('.'),
            title = text(Notification.EXTRA_TITLE),
            bigTitle = text(Notification.EXTRA_TITLE_BIG),
            text = text(Notification.EXTRA_TEXT),
            bigText = text(Notification.EXTRA_BIG_TEXT),
            subText = text(Notification.EXTRA_SUB_TEXT),
            summaryText = text(Notification.EXTRA_SUMMARY_TEXT),
            textLines = safe { extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES) }.orEmpty()
                .mapNotNull { it?.toString() },
            conversationTitle = text(Notification.EXTRA_CONVERSATION_TITLE),
            isGroupConversation = safe { extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) } == true,
            messages = messages(Notification.EXTRA_HISTORIC_MESSAGES) + messages(Notification.EXTRA_MESSAGES),
            people = people,
            selfName = selfName,
            shortcutId = safe { n.shortcutId } ?: rankedShortcutId,
            extras = safe { extras.keySet().toList() }.orEmpty()
                .filterNot { it in read }
                .sorted()
                .mapNotNull { key ->
                    @Suppress("DEPRECATION")
                    val value = safe { describe(extras.get(key), 0) }
                    value?.let { key to it.take(LIMIT) }
                }
                .toMap(),
        )
        val words = listOf(raw.title, raw.text, raw.bigText) + raw.messages.map { it.text }
        return if (redacted != null && redacted in words) raw.copy(hidden = true) else raw
    }

    private fun message(bundle: Bundle, self: Person?): RawMessage {
        @Suppress("DEPRECATION")
        val person = bundle.getParcelable<Person>("sender_person")
        val legacy = bundle.getCharSequence("sender")?.toString()
        val sender = when {
            person != null -> person(person).takeUnless { isSelf(person, self) }
            !legacy.isNullOrEmpty() && legacy != self?.name?.toString() -> RawPerson(legacy)
            else -> null
        }
        return RawMessage(bundle.getCharSequence("text")?.toString(), bundle.getLong("time"), sender)
    }

    private fun isSelf(person: Person, self: Person?): Boolean {
        if (self == null) return false
        if (person.key != null && self.key != null) return person.key == self.key
        return person.name?.toString() == self.name?.toString() && person.uri == self.uri
    }

    private fun person(person: Person) = RawPerson(person.name?.toString(), person.key, person.uri)

    /** Readable form of an extra, or null for pictures. */
    private fun describe(value: Any?, depth: Int): String? = when {
        value == null || value is Bitmap || value is Icon || value is ByteArray || depth > 3 -> null
        value is CharSequence -> value.toString().take(LIMIT)
        value is Number || value is Boolean -> value.toString()
        value is Bundle -> value.keySet().sorted().mapNotNull { key ->
            @Suppress("DEPRECATION")
            describe(value.get(key), depth + 1)?.let { "$key=$it" }
        }.joinToString(prefix = "{", postfix = "}")
        value is Array<*> -> value.take(20).mapNotNull { describe(it, depth + 1) }.toString()
        value is Iterable<*> -> value.take(20).mapNotNull { describe(it, depth + 1) }.toString()
        value is Person -> value.name?.toString() ?: value.key
        value is IntArray -> value.take(20).toString()
        value is LongArray -> value.take(20).toString()
        else -> "<${value.javaClass.simpleName}>"
    }
}
