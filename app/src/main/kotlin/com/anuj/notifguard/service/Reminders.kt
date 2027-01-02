package com.anuj.notifguard.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.app.NotificationCompat
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.MainActivity
import com.anuj.notifguard.R
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Dates
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.DueItem
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.ui.clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What of [items] may be shown at [now]. A message naming somebody private says no date by itself any more, and a
 * reminder he asked for keeps its time and loses its words.
 */
fun shownDues(items: List<DueItem>, contacts: List<Contact>, settings: GuardSettings, now: Long): List<DueItem> {
    val private = contacts.filter { it.tier == Tier.PRIVATE }
    val ids = private.map { it.id }.toSet()
    return items.mapNotNull { item ->
        if (item.contactId != null && item.contactId in ids) return@mapNotNull null
        val hidden = listOfNotNull(item.text, item.senderName, item.groupName).any { Dates.namesPrivate(it, item.packageName, private) }
        val due = item.due?.takeIf { settings.dueDates && !hidden && it > now }
        if (due == null && item.remind == null) return@mapNotNull null
        if (hidden) item.copy(due = null, senderName = "", groupName = null, text = "") else item.copy(due = due)
    }
}

/** "Tomorrow, 10:00 am", or only the day where no time was said. */
fun whenDue(at: Long, allDay: Boolean, now: Long): String {
    val day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
    val name = when (ChronoUnit.DAYS.between(today, day)) {
        0L -> "Today"
        1L -> "Tomorrow"
        -1L -> "Yesterday"
        in 2L..6L -> day.format("EEEE")
        else -> day.format("d MMMM")
    }
    return if (allDay) name else "$name, ${clock(at)}"
}

private fun LocalDate.format(pattern: String) = DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH).format(this)

/** When a due date is reminded of: the evening before, and two hours ahead, or early that day where no time was said. */
fun duePoints(due: Long, allDay: Boolean, zone: ZoneId = ZoneId.systemDefault()): List<Long> {
    val day = Instant.ofEpochMilli(due).atZone(zone).toLocalDate()
    fun at(date: LocalDate, hour: Int) = date.atTime(LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()
    return listOf(at(day.minusDays(1), 19), if (allDay) at(day, 7) else due - 2 * 3_600_000)
}

/**
 * Says what has become due, and wakes the phone for what comes next. What was said is kept on the message itself, so a
 * process that was killed picks up where it left off.
 */
class Reminders(
    private val context: Context,
    private val repository: GuardRepository,
    private val ping: () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val alarm: (Long?) -> Unit = { DueAlarm.setFor(context, it) },
) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val ticking = Mutex()

    /** Runs until cancelled. */
    suspend fun follow() {
        repository.awaitReady()
        combine(repository.dues.all(), repository.contacts, repository.settings) { _, _, _ -> }.collect { tick() }
    }

    suspend fun tick() = ticking.withLock {
        repository.awaitReady()
        // Not known who is private while locked, so nothing is said.
        if (repository.locked.value) return@withLock
        val now = clock()
        val contacts = repository.contacts.value
        val settings = repository.settings.value.at(now)
        val items = shownDues(repository.dues.all().first(), contacts, settings, now)
        var said = false
        val next = mutableListOf<Long>()
        items.forEach { item ->
            item.remind?.let { at ->
                if (at > now) next += at
                else if (post(REMIND, item, "Reminder", now)) {
                    repository.dues.reminded(item.id)
                    said = true
                }
            }
            val due = item.due?.takeUnless { item.changed } ?: return@forEach
            // What had passed when the message came is not made up for.
            val (passed, ahead) = duePoints(due, item.allDay).filter { it > maxOf(item.told, item.time) }.partition { it <= now }
            next += ahead
            if (passed.isNotEmpty() && post(DUE, item, "Due ${whenDue(due, item.allDay, now).replaceFirstChar(Char::lowercase)}", now)) {
                repository.dues.told(item.id, now)
                said = true
            }
        }
        if (said && settings.guardOn) ping()
        alarm(next.minOrNull())
        withdraw(contacts)
    }

    /** Takes down what was said of somebody who has turned private since. */
    private fun withdraw(contacts: List<Contact>) {
        val private = contacts.filter { it.tier == Tier.PRIVATE }
        runCatching { manager.activeNotifications }.getOrNull().orEmpty().filter { it.tag == DUE || it.tag == REMIND }.forEach {
            val extras = it.notification.extras
            val words = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            if (Dates.namesPrivate(words, extras.getString(FROM).orEmpty(), private)) manager.cancel(it.tag, it.id)
        }
    }

    /** False if the phone doesn't let it, and it stays to be seen in the Inbox. */
    private fun post(tag: String, item: DueItem, title: String, now: Long): Boolean {
        if (!manager.areNotificationsEnabled()) return false
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Due dates and reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Exams, deadlines and what you asked to be reminded of"
            },
        )
        if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun builder(heading: String) = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(heading)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setWhen(now)
            .setLocalOnly(true)
        val who = item.groupName ?: item.senderName
        val words = listOf(who, item.text).filter { it.isNotEmpty() }.joinToString(": ")
        // The lock screen gets no words of anybody's.
        val locked: Notification = builder("Reminder").build()
        val note = builder(title)
            .setContentText(words)
            .addExtras(Bundle().apply { putString(FROM, item.packageName) })
            .setStyle(NotificationCompat.BigTextStyle().bigText(words))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(locked)
            .build()
        return runCatching { manager.notify(tag, item.id.toInt(), note) }.isSuccess
    }

    companion object {
        const val DUE = "due"
        const val REMIND = "remind"
        private const val CHANNEL = "due"
        /** The app the words came from, as its names for people are the ones that count. */
        private const val FROM = "due_from"
    }
}

/** The alarm for [Reminders], for a phone that is asleep when the time comes. */
class DueAlarm : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val graph = (context.applicationContext as GuardApp).graph
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            runCatching { graph.reminders.tick() }
            pending?.finish()
        }
    }

    companion object {
        fun setFor(context: Context, at: Long?) {
            val alarms = context.getSystemService(AlarmManager::class.java) ?: return
            val intent = PendingIntent.getBroadcast(context, 0, Intent(context, DueAlarm::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            if (at == null) return alarms.cancel(intent)
            // It can be taken away between asking and setting.
            if (PingAgain.onTime(context) && runCatching { alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent) }.isSuccess) return
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }
}
