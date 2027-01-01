package com.anuj.notifguard.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.anuj.notifguard.MainActivity
import com.anuj.notifguard.R
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.initial
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

/**
 * What stays in the shade for private messages once their animation is over: a first letter and how many are unread.
 * No name, words or app, no sound, and nothing on the lock screen or a watch. Opens the vault, and goes once they are read.
 */
class PrivateNotes(private val context: Context, private val repository: GuardRepository) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** The count last shown for each contact. Kept, so that one he swiped away stays away until there is more. */
    private val shown = context.getSharedPreferences("private_notes", Context.MODE_PRIVATE)

    /** Runs until cancelled. */
    suspend fun follow() {
        repository.awaitReady()
        // Android drops every notification when it restarts, and may when the app is updated.
        val run = "${Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)}.${context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime}"
        if (shown.getString(RUN, null) != run) shown.edit().clear().putString(RUN, run).apply()
        combine(repository.messages(Box.VAULT), repository.contacts, repository.settings, allowedAgain) { messages, contacts, settings, _ ->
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
        shown.all.keys.filter { it != RUN && it !in kept }.forEach {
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
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentText(if (count == 1) "1 message" else "$count messages")
            .setWhen(messages.maxOf { it.time })
            .setShowWhen(true)
            .setContentTitle(contact.initial)
            .setNumber(count)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setLocalOnly(true)
            .build()
    }

    companion object {
        /** Turned up when he comes back to the app: he may have allowed notifications just now. */
        val allowedAgain = MutableStateFlow(0)
        private const val TAG = "private"
        private const val CHANNEL = "private"
        private const val RUN = "run"
    }
}
