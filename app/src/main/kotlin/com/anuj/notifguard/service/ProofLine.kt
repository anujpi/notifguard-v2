package com.anuj.notifguard.service

import android.app.Notification
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred

/**
 * The connected listener, as the self-test sees it. Should the process die, Android drops the listener's hints with it
 * and the next one to connect sets them afresh, so a lifted mute never outlives the app.
 *
 * @param silence sets the mute. @param wanted what it should be right now.
 */
class ProofListener(
    private val silence: (Boolean) -> Unit,
    private val wanted: () -> Boolean,
    val alertedAt: (key: String) -> Long,
    private val handler: Handler = Handler(Looper.getMainLooper()),
) {
    var lifted = false
        private set
    var disturbed = false
        private set
    private val late = Runnable { restore() }

    /** Only a mute that is meant to be on can be lifted, and never for longer than [LIMIT_MILLIS]. */
    fun lift(): Boolean {
        if (!wanted()) return false
        disturbed = false
        lifted = true
        handler.postDelayed(late, LIMIT_MILLIS)
        silence(false)
        return true
    }

    fun restore() {
        if (!lifted) return
        lifted = false
        handler.removeCallbacks(late)
        silence(wanted())
    }

    /** Somebody else's has arrived: theirs must not go on sounding for the test's sake. */
    fun other() {
        if (!lifted) return
        disturbed = true
        restore()
    }

    companion object {
        const val LIMIT_MILLIS = 4_000L
    }
}

/** Where the listener and the self-test meet. Main thread only. */
object ProofLine {
    const val CHANNEL = "proof"
    const val TAG = "proof"

    var listener: ProofListener? = null
    private val waiting = HashMap<Int, CompletableDeferred<String>>()

    fun expect(id: Int): Deferred<String> = CompletableDeferred<String>().also { waiting[id] = it }

    /** Every notification posted passes here. Only this app can post under its own package, so no other can play the test. */
    fun posted(sbn: StatusBarNotification, own: String) {
        if (sbn.packageName != own) {
            // Music and downloads update all the time and make no sound of their own.
            if (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT == 0) listener?.other()
        } else if (sbn.notification.channelId == CHANNEL && sbn.tag == TAG) {
            waiting.remove(sbn.id)?.complete(sbn.key)
        }
    }
}
