package com.anuj.notifguard.service

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.anuj.notifguard.ChatOpener
import com.anuj.notifguard.Opened
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.data.Chat
import com.anuj.notifguard.core.HandleType

/** Keeps the tap action of recent notifications, so a chat can be opened after its notification is gone. */
class ActionStore(private val context: Context) : ChatOpener {
    private val intents = object : LinkedHashMap<String, PendingIntent>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PendingIntent>) = size > 200
    }

    fun remember(key: String, intent: PendingIntent?) {
        if (intent != null) synchronized(intents) { intents[key] = intent }
    }

    private val replies = Replies()
    override val answerable get() = replies.answerable
    override fun heard(key: String, postTime: Long, chat: Chat) = replies.heard(key, postTime, chat)
    override fun reply(chat: Chat, text: String) = replies.send(context, chat, text)
    fun offer(key: String, postTime: Long, notification: Notification) = replies.offer(key, postTime, replyAction(notification))

    // Sent at once, on the caller's thread: a tap waits for nothing.
    override fun open(notificationKey: String, packageName: String, link: String?): Opened {
        val intent = synchronized(intents) { intents[notificationKey] }
        return when {
            intent != null && send(intent) -> Opened.ACTION
            link != null && start(Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(packageName)) -> Opened.LINK
            start(front(packageName)) -> Opened.APP
            else -> Opened.NOTHING
        }
    }

    private fun front(packageName: String): Intent? =
        context.packageManager.getLaunchIntentForPackage(packageName)
            // The call screen and telecom service have no icon of their own; the dialer stands for them.
            ?: Intent(Intent.ACTION_DIAL).takeIf { packageName in AppNames.phone }

    private fun start(intent: Intent?): Boolean =
        intent != null && runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    private fun send(intent: PendingIntent): Boolean = runCatching {
        val options = if (Build.VERSION.SDK_INT >= 34) {
            @Suppress("DEPRECATION")
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(
                    if (Build.VERSION.SDK_INT >= 36) ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
                    else ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                )
                .toBundle()
        } else {
            null
        }
        intent.send(context, 0, null, null, null, null, options)
    }.isSuccess
}

/**
 * A link straight to a one-to-one chat, for when the notification's own action is gone. Only WhatsApp has one that
 * is certain: by full number, taken from the chat's id, or else from the one number the contact was linked by.
 * [contact] null for a group, which has no such link.
 */
fun chatLink(packageName: String, shortcutId: String?, contact: Contact?): String? {
    if (packageName !in AppNames.whatsApp || contact == null) return null
    fun ofChat(id: String?) = id?.takeIf { it.endsWith("@s.whatsapp.net") }
        ?.substringBefore('@')?.substringBefore(':')?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
    // Without a "+" the country is unknown, and the link would reach somebody else.
    fun ofNumber(value: String) = value.trim().takeIf { it.startsWith("+") }?.filter(Char::isDigit)?.takeIf { it.length >= 8 }
    val number = ofChat(shortcutId) ?: contact.handles
        .mapNotNull {
            when (it.type) {
                HandleType.SHORTCUT_ID -> ofChat(it.value)
                HandleType.PHONE -> ofNumber(it.value)
                else -> null
            }
        }
        .distinct().singleOrNull()
    return number?.let { "https://wa.me/$it" }
}
