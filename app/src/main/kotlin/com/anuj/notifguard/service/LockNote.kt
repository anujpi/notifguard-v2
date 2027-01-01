package com.anuj.notifguard.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.anuj.notifguard.MainActivity
import com.anuj.notifguard.R

/** What the lock screen says of private messages, where no banner can be drawn. */
interface LockNote {
    /** Says that [count] came since the phone was locked. False if the phone doesn't let it. */
    fun show(count: Int): Boolean
    fun clear()
}

/**
 * Anyone who picks up the phone can read this, so it says that something private came and how much: no name, letter, words or
 * app. It makes no sound and no buzz of its own, as the ping is played by [Alerter]. It is gone once the phone is unlocked.
 */
class AndroidLockNote(private val context: Context) : LockNote {
    private val manager = context.getSystemService(NotificationManager::class.java)

    override fun show(count: Int): Boolean {
        if (!manager.areNotificationsEnabled()) return false
        // High, so that it stands with the ones that matter there and may light the screen.
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Private, on the lock screen", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Only that a private message came, not from whom"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val open = PendingIntent.getActivity(
            context, ID, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(if (count == 1) "Private message" else "$count private messages")
            .setContentText("Unlock to see")
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setLocalOnly(true)
            .build()
        return runCatching { manager.notify(TAG, ID, note) }.isSuccess
    }

    override fun clear() = manager.cancel(TAG, ID)

    private companion object {
        const val TAG = "locked"
        const val CHANNEL = "private_locked"
        const val ID = 1
    }
}
