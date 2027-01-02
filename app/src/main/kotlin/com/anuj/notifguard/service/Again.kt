package com.anuj.notifguard.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.anuj.notifguard.core.inMode
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.PingPlayer
import com.anuj.notifguard.core.AlertKind
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Decision
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.GuardRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/**
 * "Ping again if I miss it". What waits is held in memory only, on the main thread: if the process dies it is lost,
 * which is fine, as the message is still in the shade and in the Inbox.
 */
class Again(
    private val repository: GuardRepository,
    private val pings: PingPlayer,
    private val banner: (Decision, Contact) -> Unit,
    private val log: (RawNotification, String) -> Unit,
    /** Returns once what arrived has been stored. */
    private val stored: suspend () -> Unit,
    private val main: CoroutineScope,
    private val clock: () -> Long,
    /** Whether what the banner would say was written by somebody who is private by now. */
    private val hidden: (Decision) -> Boolean,
    private val reading: CoroutineContext,
    /** Wakes the phone at that time, or no longer for null. */
    private val alarm: (Long?) -> Unit,
) {
    private class Waiting(val decision: Decision, val due: Long, val minutes: Int) {
        val raw get() = decision.parsed.raw
        val byLine get() = decision.reason == LINE
        /** How many the line said when last posted. */
        var said = 0
    }

    /** By contact. */
    private val waiting = LinkedHashMap<Long, Waiting>()
    private var shade: ShadeControl? = null
    private val playing = Mutex()
    private var timer: Job? = null
    private var armed: Long? = null

    /** For every notification, once it has been dealt with. */
    fun posted(decision: Decision, shade: ShadeControl, arrived: Long, replay: Boolean) {
        // The newest one, so that a service that was let go is not held on to.
        this.shade = shade
        val raw = decision.parsed.raw
        val own = raw.messages.lastOrNull().let { it != null && it.sender == null }
        // He answered, or WhatsApp's line came again with nothing new and no more than before: something was read.
        waiting.values.removeAll {
            if (it.raw.key != raw.key) return@removeAll false
            val read = it.byLine && decision.newMessages.isEmpty() && raw.postTime - it.raw.postTime > LINE_REPOST && count(raw) <= it.said
            if (it.byLine) it.said = count(raw)
            own || read
        }
        val contact = decision.contact
        if (!own && !replay && contact != null) {
            val minutes = contact.againAfter
            val before = waiting[contact.id]
            if (decision.alert == AlertKind.PICKED) {
                if (contact.tier == Tier.PICKED && minutes != null) waiting[contact.id] = Waiting(decision, arrived + minutes * 60_000L, minutes).also { it.said = count(raw) }
            } else if (before != null && before.byLine && decision.newMessages.isNotEmpty() && raw.postTime - before.raw.postTime < LINE_REPOST) {
                // The chat's own notification brings the words for the line: that is where they are stored.
                waiting[contact.id] = Waiting(decision.copy(showBanner = before.decision.showBanner), before.due, before.minutes)
            }
        }
        arm()
    }

    /** Plays whatever has become due. The timer and the alarm may both ask; each is played once. */
    suspend fun due() = playing.withLock {
        while (true) {
            val (id, next) = waiting.entries.firstOrNull { it.value.due <= clock() }?.toPair() ?: break
            val unread = runCatching { withContext(reading) { unread(id, next.decision) } }.getOrDefault(false)
            // He may have answered, or they may have written again, while that was read.
            if (waiting[id] !== next) continue
            waiting.remove(id)
            if (unread) runCatching { play(id, next) }
        }
        arm()
        // An alarm that came early is used up.
        armed?.let(alarm)
    }

    private suspend fun unread(id: Long, decision: Decision): Boolean {
        val key = decision.parsed.raw.key
        val said = decision.newMessages.map { it.text }
        if (shade?.has(key) != true) return false
        stored()
        return repository.messages(Box.INBOX).first().any { it.contactId == id && it.notificationKey == key && !it.read && !it.mine && it.text in said }
    }

    private fun play(id: Long, it: Waiting) {
        val now = clock()
        val saved = repository.contacts.value.firstOrNull { c -> c.id == id }?.standing(now) ?: return
        val settings = repository.settings.value.at(now)
        val contact = settings.inMode(listOf(saved), now).first.single()
        if (!contact.enabled || contact.tier != Tier.PICKED || contact.againAfter == null || !settings.guardOn) return
        pings.ping(contact)
        if (settings.bannersOn && it.decision.showBanner && !hidden(it.decision)) banner(it.decision, contact)
        if (settings.debugLogging) log(it.raw, "${it.decision.reason}. Pinged again after ${it.minutes} min")
    }

    private fun arm() {
        val next = waiting.values.minOfOrNull { it.due }
        if (next == armed) return
        armed = next
        timer?.cancel()
        alarm(next)
        timer = next?.let { at ->
            main.launch {
                // A wait alone stands still while the phone sleeps.
                while (true) {
                    val left = at - clock()
                    if (left <= 0) break
                    delay(left.coerceAtMost(30_000))
                }
                // Apart from the timer, which is cancelled as soon as something else is next.
                main.launch { due() }
            }
        }
    }

    private fun count(raw: RawNotification) = number.find(raw.text.orEmpty().trim())?.value?.toIntOrNull() ?: 0

    private companion object {
        const val LINE = "picked-line"
        /** WhatsApp posts the same line again within moments, and a chat's own notification trails it by as little. */
        const val LINE_REPOST = 3_000L
        val number = Regex("^\\d+")
    }
}

/** The alarm for [Again], for a phone that is asleep when the time comes. */
class PingAgain : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val graph = (context.applicationContext as GuardApp).graph
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            runCatching {
                graph.repository.awaitReady()
                graph.processor.again.due()
            }
            pending?.finish()
        }
    }

    companion object {
        /** Also true without the permission where battery use is unrestricted. */
        fun onTime(context: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

        /** On the minute where that is allowed; otherwise Android may be some minutes late with it. */
        fun setFor(context: Context, at: Long?) {
            val alarms = context.getSystemService(AlarmManager::class.java) ?: return
            val intent = PendingIntent.getBroadcast(context, 0, Intent(context, PingAgain::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            if (at == null) return alarms.cancel(intent)
            // It can be taken away between asking and setting.
            if (onTime(context) && runCatching { alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent) }.isSuccess) return
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }
}
