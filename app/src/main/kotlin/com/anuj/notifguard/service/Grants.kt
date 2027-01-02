package com.anuj.notifguard.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.anuj.notifguard.AccessStatus
import com.anuj.notifguard.MainActivity
import com.anuj.notifguard.R
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.linkedByNumber

/** A grant that something he set up depends on. */
enum class Grant(val title: String, val text: String) {
    CONTACTS("NotifGuard can't read contacts", "People linked by number aren't recognised. Tap to allow it again."),
    OVERLAY("NotifGuard can't show banners", "Show over other apps is off. Tap to allow it again."),
    BATTERY("The phone may close NotifGuard", "Battery use is restricted. Tap to set it to Unrestricted again."),
    NOTIFICATIONS("NotifGuard's notifications are off", "Tap to allow them again."),
}

/** The grants that are off and that a current contact or setting needs. */
fun lacking(status: AccessStatus, contacts: List<Contact>, settings: GuardSettings): Set<Grant> {
    val current = contacts.filter { it.enabled || it.backAt != null }
    val private = current.any { it.tier == Tier.PRIVATE }
    val banners = private || settings.bannersOn && (current.any { it.tier == Tier.PICKED } || settings.words.isNotEmpty())
    return setOfNotNull(
        Grant.CONTACTS.takeIf { !status.contacts && current.any { it.copy(enabled = true).linkedByNumber } },
        Grant.OVERLAY.takeIf { !status.overlay && banners },
        Grant.BATTERY.takeIf { !status.unrestrictedBattery },
        Grant.NOTIFICATIONS.takeIf { !status.notifications && private && (settings.privateInShade || settings.privateOnLock) },
    )
}

/** Says each loss once. One that is given back may be said again. */
class GrantNotes(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val told = context.getSharedPreferences("grant_notes", Context.MODE_PRIVATE)

    fun update(lacking: Set<Grant>) {
        val before = told.getStringSet(TOLD, emptySet()).orEmpty()
        Grant.entries.filter { it !in lacking }.forEach { manager.cancel(TAG, it.ordinal) }
        val now = lacking.filter { it.name in before || say(it) }
        told.edit().putStringSet(TOLD, now.mapTo(HashSet()) { it.name }).apply()
    }

    /** False where it could not be posted, so that it is tried again. */
    private fun say(grant: Grant): Boolean {
        if (!manager.areNotificationsEnabled()) return false
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "When something is switched off", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(
            context, grant.ordinal, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(grant.title)
            .setContentText(grant.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(grant.text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .build()
        return runCatching { manager.notify(TAG, grant.ordinal, note) }.isSuccess
    }

    private companion object {
        const val TAG = "grant"
        const val CHANNEL = "grant"
        const val TOLD = "told"
    }
}
