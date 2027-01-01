package com.anuj.notifguard.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.anuj.notifguard.MainActivity
import com.anuj.notifguard.R
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.initial
import kotlinx.coroutines.flow.combine

/**
 * What stays in the shade for private messages once their animation is over: a first letter and how many are unread.
 * No name, words or app, no sound, and on the lock screen not even the letter. Opens the vault, and goes once they are read.
 */
class PrivateNotes(private val context: Context, private val repository: GuardRepository) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** The count last shown for each contact. Kept, so that one he swiped away stays away until there is more. */
    private val shown = context.getSharedPreferences("private_notes", Context.MODE_PRIVATE)

    /** Runs until cancelled. */
    suspend fun follow() {
        repository.awaitReady()
        combine(repository.messages(Box.VAULT), repository.contacts, repository.settings) { messages, contacts, settings ->
            if (settings.privateInShade) waiting(messages, contacts) else emptyMap()
        }.collect(::show)
    }

    private fun waiting(messages: List<StoredMessage>, contacts: List<Contact>): Map<Contact, List<StoredMessage>> {
        val unread = messages.filter { !it.read }.groupBy { it.contactId }
        return contacts.filter { it.enabled && it.tier == Tier.PRIVATE }
            .mapNotNull { c -> unread[c.id]?.let { c to it } }.toMap()
    }

    private fun show(waiting: Map<Contact, List<StoredMessage>>) {
        val edit = shown.edit()
        val kept = waiting.keys.map { it.id.toString() }.toSet()
        shown.all.keys.filter { it !in kept }.forEach {
            manager.cancel(TAG, it.toInt())
            edit.remove(it)
        }
        if (manager.areNotificationsEnabled()) waiting.forEach { (contact, messages) ->
            val key = contact.id.toString()
            if (shown.getInt(key, 0) == messages.size) return@forEach
            runCatching { manager.notify(TAG, contact.id.toInt(), note(contact, messages)) }
            edit.putInt(key, messages.size)
        }
        edit.apply()
    }

    private fun note(contact: Contact, messages: List<StoredMessage>) = run {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Private messages", NotificationManager.IMPORTANCE_LOW).apply {
                description = "A first letter and a count, without a sound"
            },
        )
        val count = messages.size
        val open = PendingIntent.getActivity(
            context, contact.id.toInt(),
            Intent(context, MainActivity::class.java).putExtra(MainActivity.VAULT_OF, contact.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun plain() = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentText(if (count == 1) "1 message" else "$count messages")
            .setWhen(messages.maxOf { it.time })
            .setShowWhen(true)
        plain()
            .setContentTitle(contact.initial)
            .setNumber(count)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(plain().setContentTitle("Private").build())
            .build()
    }

    private companion object {
        const val TAG = "private"
        const val CHANNEL = "private"
    }
}
