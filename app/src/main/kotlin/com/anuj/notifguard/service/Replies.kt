package com.anuj.notifguard.service

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.anuj.notifguard.data.Chat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The way to answer that a chat app puts on its notification, or null. */
fun replyAction(notification: Notification): Notification.Action? {
    val typed = notification.actions.orEmpty().filter { a -> a.actionIntent != null && a.remoteInputs.orEmpty().any { it.allowFreeFormInput } }
    // Two without a word on which is the reply: better none than the wrong one.
    return typed.firstOrNull { it.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY } ?: typed.singleOrNull()
}

/**
 * Keeps the answer that came with a chat's last notification, which works after that notification is gone. Filed by
 * chat and not by notification: an app may use one notification for somebody else later, and a reply must never reach them.
 */
class Replies {
    private class Offer(val postTime: Long, val action: Notification.Action?)

    private val offers = object : LinkedHashMap<String, Offer>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Offer>) = size > 200
    }
    private val actions = LinkedHashMap<Chat, Notification.Action>()
    private val open = MutableStateFlow(emptySet<Chat>())
    val answerable = open.asStateFlow()

    @Synchronized
    fun offer(key: String, postTime: Long, action: Notification.Action?) {
        offers[key] = Offer(postTime, action)
        // To Android two actions that differ only in what they carry are one, which then carries what was put in last.
        // Whoever else holds this one would write to the chat it came from now.
        if (action != null) drop { it.actionIntent == action.actionIntent }
    }

    @Synchronized
    fun heard(key: String, postTime: Long, chat: Chat) {
        val action = offers[key]?.takeIf { it.postTime == postTime }?.action ?: return
        actions.remove(chat)
        actions[chat] = action
        if (actions.size > 100) actions.remove(actions.keys.first())
        open.value = actions.keys.toSet()
    }

    private fun drop(which: (Notification.Action) -> Boolean) {
        if (actions.values.removeAll(which)) open.value = actions.keys.toSet()
    }

    fun send(context: Context, chat: Chat, text: String): Boolean {
        val action = synchronized(this) { actions[chat] } ?: return false
        val inputs = action.remoteInputs.orEmpty()
        val answers = Bundle().apply { inputs.filter { it.allowFreeFormInput }.forEach { putCharSequence(it.resultKey, text) } }
        val filled = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        RemoteInput.addResultsToIntent(inputs, filled, answers)
        RemoteInput.setResultsSource(filled, RemoteInput.SOURCE_FREE_FORM_INPUT)
        val sent = runCatching { action.actionIntent.send(context, 0, filled) }.isSuccess
        if (!sent) synchronized(this) {
            actions.remove(chat)
            open.value = actions.keys.toSet()
        }
        return sent
    }
}
