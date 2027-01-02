package com.anuj.notifguard.service

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.content.ContextCompat
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.RealAppGraph
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.data.keepTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Wires Android's callbacks to [GuardProcessor]; it holds no policy. */
class GuardListenerService : NotificationListenerService() {
    private val graph: RealAppGraph get() = (application as GuardApp).graph
    private var scope: CoroutineScope? = null
    private var tidying: Job? = null

    private val shade = object : ShadeControl {
        override fun cancel(key: String) {
            runCatching { cancelNotification(key) }
        }

        override fun active(): List<RawNotification> = current().map(::extract)

        override fun shows(key: String, postTime: Long): Boolean =
            runCatching { getActiveNotifications(arrayOf(key)) }.getOrNull().orEmpty().any { it.postTime == postTime }

        override fun has(key: String): Boolean =
            runCatching { getActiveNotifications(arrayOf(key)) }.getOrNull().orEmpty().any { it.key == key }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // With no screen lock there is no USER_PRESENT, only SCREEN_ON.
            if (intent.action == Intent.ACTION_USER_PRESENT || !graph.isLocked()) {
                graph.processor.unlocked()
                // In case the app started behind a dark screen.
                graph.banners.warm(graph.repository.contacts.value)
            }
        }
    }
    private var watchingScreen = false

    private val proof = ProofListener(::silence, { graph.repository.settings.value.guardOn && !graph.repository.locked.value }, ::alertedAt)

    override fun onListenerConnected() {
        GuardState.connected.value = true
        ProofLine.listener = proof
        (application as GuardApp).watchdog.connected()
        watchScreen()
        scope?.cancel()
        val scope = MainScope().also { scope = it }
        val repository = graph.repository
        scope.launch {
            repository.settings.map { it.guardOn }.combine(repository.locked) { on, locked -> on && !locked }.distinctUntilChanged().collect(::silence)
        }
        scope.launch { repository.keepTime() }
        scope.launch {
            repository.awaitReady()
            repository.nextBack().collect { runCatching { BackOn.setFor(applicationContext, it) } }
        }
        scope.launch { PrivateNotes(applicationContext, repository).follow() }
        scope.launch {
            repository.awaitReady()
            // And again on every change: someone may become private with their notification still showing.
            repository.contacts.combine(repository.locked) { people, _ -> people }.collect {
                sweep()
                graph.banners.warm(it)
            }
        }
    }

    override fun onListenerDisconnected() {
        stop()
        requestRebind(ComponentName(this, GuardListenerService::class.java))
        // If asking is not enough it tries harder, and says so if that fails too.
        (application as GuardApp).watchdog.check()
    }

    override fun onDestroy() {
        stop()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        ProofLine.posted(sbn, packageName)
        handle(sbn, replay = false)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return
        // "Clear all" removes dozens at once, and each look reads the whole shade: one look for all.
        if (tidying?.isActive == true) return
        tidying = scope?.launch {
            delay(100)
            runCatching { graph.processor.removed(shade) }
        }
    }

    private fun stop() {
        GuardState.connected.value = false
        proof.restore()
        if (ProofLine.listener === proof) ProofLine.listener = null
        scope?.cancel()
        scope = null
        if (watchingScreen) {
            unregisterReceiver(screen)
            watchingScreen = false
        }
    }

    private fun watchScreen() {
        if (watchingScreen) return
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT).apply { addAction(Intent.ACTION_SCREEN_ON) }
        ContextCompat.registerReceiver(this, screen, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        watchingScreen = true
    }

    /** Stops every app's sound and vibration while the guard is on; NotifGuard plays its own. */
    private fun silence(on: Boolean) {
        runCatching { requestListenerHints(if (on) HINT_HOST_DISABLE_NOTIFICATION_EFFECTS else 0) }
    }

    private fun alertedAt(key: String): Long {
        val ranking = Ranking()
        val found = runCatching { currentRanking?.getRanking(key, ranking) == true }.getOrDefault(false)
        return if (found) ranking.lastAudiblyAlertedMillis.coerceAtLeast(0) else 0
    }

    private fun sweep() {
        // Children before summaries, so a summary is judged after its chats.
        current().sortedBy { it.notification.flags and Notification.FLAG_GROUP_SUMMARY }
            .forEach { handle(it, replay = true) }
    }

    private fun current(): List<StatusBarNotification> =
        (runCatching { activeNotifications }.getOrNull() ?: inParts()).filter { it.packageName != packageName }

    /** A full shade can be too big for Android to hand over at once. */
    private fun inParts(): Array<StatusBarNotification> =
        runCatching { currentRanking.orderedKeys }.getOrNull().orEmpty().toList().chunked(10)
            .flatMap { keys -> runCatching { getActiveNotifications(keys.toTypedArray()) }.getOrNull().orEmpty().toList() }
            .toTypedArray()

    private fun extract(sbn: StatusBarNotification): RawNotification {
        val ranking = Ranking()
        val found = runCatching { currentRanking?.getRanking(sbn.key, ranking) == true }.getOrDefault(false)
        val shortcut = if (found && Build.VERSION.SDK_INT >= 30) ranking.conversationShortcutInfo?.id else null
        return RawExtractor.extract(sbn, if (found) ranking.importance else 3, shortcut)
    }

    private fun handle(sbn: StatusBarNotification, replay: Boolean) {
        if (sbn.packageName == packageName) return
        // A crash here would unbind the listener and let everything through.
        runCatching {
            graph.actions.remember(sbn.key, sbn.notification.contentIntent)
            graph.actions.offer(sbn.key, sbn.postTime, sbn.notification)
            graph.processor.process(extract(sbn), shade, replay)
        }.onFailure { android.util.Log.e("NotifGuard", "Could not handle a notification", it) }
    }

    companion object {
        val connected: Boolean get() = GuardState.connected.value
    }
}
