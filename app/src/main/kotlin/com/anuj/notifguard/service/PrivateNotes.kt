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
import com.anuj.notifguard.data.Unread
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
        val unread = repository.unreadByContact(Box.VAULT)
        combine(unread, repository.contacts, repository.settings, repository.locked, allowedAgain) { counts, contacts, settings, locked, _ ->
            // Not known who is private while locked, so what is up stays as it is.
            if (locked) null else if (settings.privateInShade) waiting(counts, contacts) else emptyMap()
        }.collect { if (it != null) show(it) }
    }

    private fun waiting(counts: List<Unread>, contacts: List<Contact>): Map<Contact, Unread> {
        val unread = counts.associateBy { it.contactId }
        return contacts.filter { it.enabled && it.tier == Tier.PRIVATE }
            .mapNotNull { c -> unread[c.id]?.let { c to it } }.toMap()
    }

    private fun show(waiting: Map<Contact, Unread>) {
        val edit = shown.edit()
        val kept = waiting.keys.map { it.id.toString() }.toSet()
        shown.all.keys.filter { it != RUN && it !in kept }.forEach {
            manager.cancel(TAG, it.toInt())
            edit.remove(it)
        }
        if (manager.areNotificationsEnabled()) waiting.forEach { (contact, unread) ->
            val key = contact.id.toString()
            if (shown.getInt(key, 0) == unread.count) return@forEach
            runCatching { manager.notify(TAG, contact.id.toInt(), note(contact, unread)) }
            edit.putInt(key, unread.count)
        }
        edit.apply()
    }

    private fun note(contact: Contact, unread: Unread) = run {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Private messages", NotificationManager.IMPORTANCE_LOW).apply {
                description = "A first letter and a count, without a sound"
            },
        )
        val count = unread.count
        val open = PendingIntent.getActivity(
            context, contact.id.toInt(),
            Intent(context, MainActivity::class.java).putExtra(MainActivity.VAULT_OF, contact.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentText(if (count == 1) "1 message" else "$count messages")
            .setWhen(unread.newest)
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
