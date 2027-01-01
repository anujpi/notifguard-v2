package com.anuj.notifguard

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ContactKind
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.AesCrypto
import kotlin.math.abs
import kotlin.random.Random

class FakeCrypto(key: ByteArray = Random.nextBytes(32)) : AesCrypto({ key })

/** A key the phone can be made to hold back, and that counts what is opened with it. */
class WatchedCrypto(key: ByteArray = ByteArray(32) { it.toByte() }) : AesCrypto({ key }) {
    @Volatile var withheld = false
    val opened = java.util.concurrent.atomic.AtomicInteger()

    override fun available() = !withheld && super.available()
    override fun encrypt(plain: String): ByteArray {
        check(!withheld) { "Encryption key unavailable" }
        return super.encrypt(plain)
    }

    override fun decrypt(data: ByteArray): String? {
        opened.incrementAndGet()
        return if (withheld) null else super.decrypt(data)
    }

    override fun fingerprint(value: String): String {
        check(!withheld) { "Encryption key unavailable" }
        return super.fingerprint(value)
    }
}

val PRIYA = Contact(
    name = "Priya Sharma",
    tier = Tier.PRIVATE,
    handles = listOf(
        Handle(AppNames.WHATSAPP, HandleType.NAME, "Priya"),
        Handle(AppNames.INSTAGRAM, HandleType.USERNAME, "priya_x"),
        Handle(null, HandleType.PHONE, "+91 98765 43210"),
        Handle(AppNames.SAMSUNG_DIALER, HandleType.NAME, "Priya"),
    ),
)
val RAHUL = Contact(
    name = "Rahul",
    handles = listOf(
        Handle(AppNames.WHATSAPP, HandleType.NAME, "Rahul"),
        Handle(AppNames.INSTAGRAM, HandleType.USERNAME, "rahul.v"),
        Handle(AppNames.SAMSUNG_DIALER, HandleType.NAME, "Rahul"),
        Handle(AppNames.TELEGRAM, HandleType.NAME, "Rahul"),
    ),
)
val COLLEGE = Contact(
    name = "CSE B 2027",
    kind = ContactKind.GROUP,
    handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "CSE B 2027")),
)

/** Notifications shaped like the ones the real apps post. */
object Fake {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val me = Person.Builder().setName("You").setKey("self").build()

    data class Line(
        val sender: String?,
        val text: String,
        val time: Long,
        val key: String? = null,
        val uri: String? = null,
    )

    fun sbn(
        pkg: String,
        notification: Notification,
        id: Int = 1,
        tag: String? = null,
        postTime: Long = 1_000_000,
    ): StatusBarNotification {
        @Suppress("DEPRECATION")
        return StatusBarNotification(pkg, pkg, id, tag, 10123, 1, 0, notification, Process.myUserHandle(), postTime)
    }

    private fun builder(channel: String) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentIntent(PendingIntent.getActivity(context, 0, Intent("chat"), PendingIntent.FLAG_IMMUTABLE))

    private fun style(lines: List<Line>, groupTitle: String?) = NotificationCompat.MessagingStyle(me).also { style ->
        if (groupTitle != null) style.setConversationTitle(groupTitle).setGroupConversation(true)
        lines.forEach { line ->
            val sender = line.sender?.let {
                Person.Builder().setName(it).setKey(line.key).setUri(line.uri).build()
            }
            style.addMessage(line.text, line.time, sender)
        }
    }

    private fun digits(seed: String) = 100_000_000_000L + abs(seed.hashCode())

    /** WhatsApp's one-to-one ids are "@lid"; the digits are not a phone number. */
    fun whatsApp(name: String, vararg lines: Line, jid: String = "${digits(name)}@lid") = sbn(
        AppNames.WHATSAPP,
        builder("individual_chat_defaults")
            .setContentTitle(name).setContentText(lines.last().text)
            .setStyle(style(lines.toList(), null))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setShortcutId(jid)
            .setGroup("group_key_messages")
            .build(),
        id = name.hashCode(),
    )

    fun dm(name: String, text: String, time: Long = 5000) = whatsApp(name, Line(name, text, time))

    fun whatsAppGroup(group: String, sender: String, text: String, time: Long = 6000, uri: String? = null) = sbn(
        AppNames.WHATSAPP,
        builder("group_chat_defaults")
            .setContentTitle("$group: $sender").setContentText(text)
            .setStyle(style(listOf(Line(sender, text, time, uri = uri)), group))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setShortcutId("919800000000-${digits(group)}@g.us")
            .setGroup("group_key_messages")
            .build(),
        id = group.hashCode(),
    )

    /** A group's unread messages, as the app posts them all again with each new one. */
    fun whatsAppGroupLines(group: String, vararg lines: Line, postTime: Long = 1_000_000) = sbn(
        AppNames.WHATSAPP,
        builder("group_chat_defaults")
            .setContentTitle("$group: ${lines.last().sender}").setContentText(lines.last().text)
            .setStyle(style(lines.toList(), group))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setShortcutId("919800000000-${digits(group)}@g.us")
            .setGroup("group_key_messages")
            .build(),
        id = group.hashCode(),
        postTime = postTime,
    )

    fun telegram(name: String, text: String, group: String? = null) = sbn(
        AppNames.TELEGRAM,
        builder("private")
            .setContentTitle(group ?: name).setContentText(text)
            .setStyle(style(listOf(Line(name, text, 6500)), group))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setShortcutId(if (group == null) "ndid_${digits(name)}" else "ndid_-${digits(group)}")
            .build(),
        id = (group ?: name).hashCode(),
    )

    fun whatsAppSummary(vararg lines: String) = sbn(
        AppNames.WHATSAPP,
        builder("silent_notifications")
            .setContentTitle("WhatsApp").setContentText("${lines.size} new messages")
            .setStyle(NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } })
            .setGroup("group_key_messages").setGroupSummary(true)
            .build(),
        id = 1,
    )

    fun instagram(username: String, text: String, time: Long = 7000) = sbn(
        AppNames.INSTAGRAM,
        builder("ig_direct")
            .setContentTitle(username).setContentText(text)
            .setStyle(style(listOf(Line(username, text, time)), null))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build(),
        id = username.hashCode(),
    )

    fun instagramGroup(group: String, sender: String, text: String) = sbn(
        AppNames.INSTAGRAM,
        builder("ig_direct")
            .setContentTitle(group).setContentText("$sender: $text")
            .setStyle(style(listOf(Line(sender, text, 7500)), group))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build(),
        id = group.hashCode(),
    )

    fun instagramLike(username: String) = sbn(
        AppNames.INSTAGRAM,
        builder("ig_likes").setContentTitle("Instagram").setContentText("$username liked your photo.")
            .setCategory(NotificationCompat.CATEGORY_SOCIAL).build(),
        id = 77,
    )

    fun missedCall(name: String, time: Long = 8000) = sbn(
        AppNames.SAMSUNG_DIALER,
        builder("missed_call").setContentTitle("Missed call").setContentText(name)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL).build(),
        id = 3,
        tag = "MissedCall",
        postTime = time,
    )

    fun ringing(name: String) = sbn(
        AppNames.SAMSUNG_INCALL,
        builder("incoming_call").setContentTitle(name).setContentText("Incoming call")
            .setCategory(NotificationCompat.CATEGORY_CALL).setOngoing(true).build(),
        id = 4,
    )

    fun plain(pkg: String, title: String, text: String, id: Int = 9, category: String? = null) = sbn(
        pkg,
        builder("general").setContentTitle(title).setContentText(text).setCategory(category).build(),
        id = id,
    )
}
