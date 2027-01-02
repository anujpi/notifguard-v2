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
import com.anuj.notifguard.data.StoredMessage
import kotlinx.coroutines.delay

/** What says that messages can't be saved, and takes it back. */
interface SaveNote {
    fun show()
    fun clear()
}

/** A message may have left the shade by the time it is written, so a failed write is tried again, and then said. */
class Keeping(
    private val inner: GuardRepository,
    private val note: SaveNote?,
    /** Waits between one try and the next. */
    private val waits: List<Long>,
    private val trace: (Throwable) -> Unit,
) : GuardRepository by inner {
    /** The last message could not be saved, so nothing more is taken out of the shade on the strength of saving it. */
    @Volatile
    var failing = false
        private set

    override suspend fun addMessages(messages: List<StoredMessage>) {
        // Once it is known to be failing, one try each is enough, or the queue behind would only grow.
        val again = if (failing) emptyList() else waits
        var tries = 0
        while (true) {
            val error = runCatching { inner.addMessages(messages) }.exceptionOrNull()
            if (error == null) {
                if (failing) note?.clear()
                failing = false
                return
            }
            if (tries == again.size) {
                trace(error)
                if (!failing) note?.show()
                failing = true
                return
            }
            delay(again[tries++])
        }
    }

    /** Only tidies up after an earlier line, so it must not stop the message behind it. */
    override suspend fun dropWordless(contactId: Long, packageName: String, from: Long) {
        runCatching { inner.dropWordless(contactId, packageName, from) }.onFailure(trace)
    }
}

class AndroidSaveNote(private val context: Context) : SaveNote {
    private val manager = context.getSystemService(NotificationManager::class.java)

    override fun show() {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "When saving fails", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, ID, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = "Nothing is tucked out of the shade until saving works again. Check that the phone has free space."
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle("NotifGuard couldn't save a message")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .build()
        runCatching { manager.notify(TAG, ID, note) }
    }

    override fun clear() = manager.cancel(TAG, ID)

    private companion object {
        const val TAG = "unsaved"
        const val CHANNEL = "unsaved"
        const val ID = 3
    }
}
