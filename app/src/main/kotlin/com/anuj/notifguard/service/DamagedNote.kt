package com.anuj.notifguard.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.anuj.notifguard.MainActivity
import com.anuj.notifguard.R
import com.anuj.notifguard.data.GuardRepository
import kotlinx.coroutines.flow.combine

/** Says outside the app that what was saved is damaged. It names nobody and counts nothing. */
class DamagedNote(private val context: Context, private val repository: GuardRepository) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** Runs until cancelled. */
    suspend fun follow() {
        repository.awaitReady()
        repository.damaged.combine(repository.locked) { damaged, open -> open.takeIf { damaged } }
            .collect { if (it != null) show(it) else manager.cancel(TAG, ID) }
    }

    private fun show(open: Boolean) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "When something saved is damaged", NotificationManager.IMPORTANCE_HIGH))
        val tap = PendingIntent.getActivity(
            context, ID, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = (if (open) "Nothing is held back. " else "Somebody you picked or hid may be missing. ") + "Tap to bring it back from a file or start over."
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle("NotifGuard's saved data is damaged")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(tap)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .build()
        // Where notifications are off, Home still says it.
        runCatching { manager.notify(TAG, ID, note) }
    }

    private companion object {
        const val TAG = "damaged"
        const val CHANNEL = "damaged"
        const val ID = 3
    }
}
