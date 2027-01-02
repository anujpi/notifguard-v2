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
import com.anuj.notifguard.core.NeverRead
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.data.keepTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/** Wires Android's callbacks to [GuardProcessor]; it holds no policy. */
class GuardListenerService : NotificationListenerService() {
    private val graph: RealAppGraph get() = (application as GuardApp).graph
    private var scope: CoroutineScope? = null
    private var tidying: Job? = null
    /** Set while the whole shade is being gone over, with the keys that arrived meanwhile. */
    private var sweeping: Snapshot? = null
    private val arrived = HashSet<String>()

    private val shade = object : ShadeControl {
        override fun cancel(key: String) {
            runCatching { cancelNotification(key) }
        }

        override fun active(): List<RawNotification> = current().mapNotNull { runCatching { extract(it) }.getOrNull() }

        // Sorted out before any of it is copied.
        override fun siblings(of: RawNotification): List<RawNotification> = current().filter {
            it.packageName == of.packageName && it.groupKey == of.groupKey && it.key != of.key &&
                it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0
        }.map(::extract)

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
    private val alarms by lazy { AlarmSound(applicationContext) }

    private val trust by lazy { AppTrust(applicationContext) }
    private val smsApp by lazy { SmsApp(applicationContext) }
    private val gate = ReadGate({ smsApp.name() }) { graph.repository.contacts.value }
    private val banks by lazy { BankBlock(applicationContext) }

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
        scope.launch { runCatching { graph.reminders.tick() } }
        scope.launch {
            repository.awaitReady()
            repository.nextBack().collect { runCatching { BackOn.setFor(applicationContext, it) } }
        }
        scope.launch {
            repository.awaitReady()
            // Without the contacts, a bank app he linked somebody in would be blocked with the rest.
            repository.locked.first { !it }
            banks.connected(repository.contacts.value, repository.settings.value, System.currentTimeMillis(), ::keepAway)
        }
        scope.launch { PrivateNotes(applicationContext, repository).follow() }
        scope.launch { DamagedNote(applicationContext, repository).follow() }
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
        sweeping?.let {
            it.stale()
            arrived += sbn.key
        }
        ProofLine.posted(sbn, packageName)
        handle(sbn, replay = false)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return
        runCatching {
            graph.processor.gone(sbn.key)
            alarms.gone(sbn.key)
        }
        // "Clear all" removes dozens at once, and each look reads the whole shade: one look for all.
        if (tidying?.isActive == true) return
        tidying = scope?.launch {
            delay(100)
            runCatching { graph.processor.removed(shade) }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?, reason: Int) {
        // Goes on to the one above, as it did before this was here.
        super.onNotificationRemoved(sbn, rankingMap, reason)
        if (sbn != null) runCatching { graph.processor.left(sbn.key, reason == REASON_CLICK) }
    }

    private fun stop() {
        GuardState.connected.value = false
        proof.restore()
        if (ProofLine.listener === proof) ProofLine.listener = null
        scope?.cancel()
        scope = null
        alarms.muted = false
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

    /** Stops every app's sound and vibration while the guard is on; Raku plays its own. */
    private fun silence(on: Boolean) {
        alarms.muted = on
        runCatching { requestListenerHints(if (on) HINT_HOST_DISABLE_NOTIFICATION_EFFECTS else 0) }
    }

    /** With a breath between one and the next, so a full shade doesn't stall the phone when a plug is pulled. */
    private suspend fun sweep() {
        val snapshot = Snapshot(shade)
        sweeping = snapshot
        arrived.clear()
        try {
            // Children before summaries, so a summary is judged after its chats.
            current().sortedBy { it.notification.flags and Notification.FLAG_GROUP_SUMMARY }.forEach {
                // One that has been posted again meanwhile was dealt with then.
                if (it.key !in arrived) handle(it, replay = true, through = snapshot)
                yield()
            }
        } finally {
            if (sweeping === snapshot) sweeping = null
        }
    }

    private fun alertedAt(key: String): Long {
        val ranking = Ranking()
        val found = runCatching { currentRanking?.getRanking(key, ranking) == true }.getOrDefault(false)
        return if (found) ranking.lastAudiblyAlertedMillis.coerceAtLeast(0) else 0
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
        if (gate.closed(sbn)) return gate.bare(sbn, if (found) ranking.importance else 3)
        val shortcut = if (found && Build.VERSION.SDK_INT >= 30) ranking.conversationShortcutInfo?.id else null
        return RawExtractor.extract(sbn, if (found) ranking.importance else 3, shortcut, doubted = trust.doubted(sbn))
    }

    private fun handle(sbn: StatusBarNotification, replay: Boolean, through: ShadeControl = shade) {
        if (sbn.packageName == packageName) return
        if (sbn.packageName in NeverRead.moneyApps) reached(sbn)
        if (gate.closed(sbn)) return pass(sbn, replay)
        // A crash here would unbind the listener and let everything through.
        // Apart, so that a tap action that can't be kept doesn't stop the rest.
        runCatching {
            graph.actions.remember(sbn.key, sbn.notification.contentIntent)
            graph.actions.offer(sbn.key, sbn.postTime, sbn.notification)
        }.onFailure { Flight.of(this).record(it) }
        runCatching { graph.processor.process(extract(sbn), through, replay) }.onFailure {
            // Only the kind of error: what it says may quote the notification.
            android.util.Log.e("Raku", "Could not handle a notification: ${it.javaClass.name}")
            val quiet = sbn.notification.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_GROUP_SUMMARY) != 0
            // What it held is not known, so it may have been a conversation.
            graph.processor.failed(it, sbn.packageName, conversation = true, audible = !replay && !quiet)
        }
        if (replay) alarms.old(sbn.key) else soundAlarm(sbn)
    }

    /** One that is never read stays as it is, and is at most heard. */
    private fun pass(sbn: StatusBarNotification, replay: Boolean) {
        runCatching {
            val importance = extract(sbn).importance
            graph.processor.passed(sbn.key, sbn.packageName, sbn.postTime, importance, replay, sbn.notification.flags)
        }.onFailure { Flight.of(this).record(it) }
        if (replay) alarms.old(sbn.key) else soundAlarm(sbn)
    }

    private fun reached(sbn: StatusBarNotification) {
        scope?.launch {
            val repository = graph.repository
            repository.awaitReady()
            if (!repository.locked.value) {
                banks.arrived(sbn.packageName, sbn.postTime, repository.contacts.value, repository.settings.value, ::keepAway)
            }
        }
    }

    /** Every kind of notification stays allowed; only these apps' are held back. */
    private fun keepAway(apps: List<String>) {
        if (Build.VERSION.SDK_INT < 31) return
        migrateNotificationFilter(
            FLAG_FILTER_TYPE_CONVERSATIONS or FLAG_FILTER_TYPE_ALERTING or FLAG_FILTER_TYPE_SILENT or FLAG_FILTER_TYPE_ONGOING,
            apps,
        )
    }

    /** The mute takes other apps' alarm sounds with it, so those are played from here. */
    private fun soundAlarm(sbn: StatusBarNotification) {
        val ranking = Ranking()
        if (currentRanking?.getRanking(sbn.key, ranking) != true) return
        val channel = ranking.channel
        if (!AlarmSound.isAlarm(channel)) return
        scope?.launch {
            graph.repository.awaitReady()
            runCatching {
                val private = graph.processor.mayBePrivate(extract(sbn))
                alarms.posted(sbn, channel, ranking.importance, ranking.matchesInterruptionFilter(), private)
            }
        }
    }

    companion object {
        val connected: Boolean get() = GuardState.connected.value
    }
}
