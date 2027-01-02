package com.anuj.notifguard.service

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationCompat
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.MainActivity
import com.anuj.notifguard.R
import com.anuj.notifguard.TURN_AGAIN
import com.anuj.notifguard.data.GuardRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Why nobody is being kept quiet. */
enum class Stopped { DEAD, NO_ACCESS }

/** What [Watchdog] needs of the phone. */
interface GuardPhone {
    /** Notification access is on. */
    fun granted(): Boolean

    /** Android has the listener bound. */
    fun connected(): Boolean
    fun rebind()

    /** Switches the listener's component off and straight on again, which makes Android look at it afresh. */
    fun toggle()

    /** Setup is done and the guard is on, so he counts on it. */
    suspend fun wanted(): Boolean

    /** Says that the guard has stopped, or with null takes that back. */
    fun warn(stopped: Stopped?)

    /** Wakes the app to look again in a while. */
    fun arm()

    /** Says which grant has been taken away that something he set up needs. Only while the guard is running. */
    suspend fun checkGrants() {}
}

/**
 * Notices a listener that Android has not bound, or has dropped, and gets it back. Where that fails it says so, as
 * otherwise everyone rings again without a word. One per process; used from the main thread.
 */
class Watchdog(
    private val phone: GuardPhone,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    /** True while a check may still get the listener back, for the screens to wait on. */
    private val working: MutableStateFlow<Boolean> = MutableStateFlow(false),
) {
    private var checking: Job? = null
    private var toggledAt: Long? = null
    /** Nothing helped. Until it connects, another try is no reason to stop saying so. */
    private var gaveUp = false

    /** A check is still trying, so it is too early to call the guard stopped. */
    val busy: Boolean get() = checking?.isActive == true

    /** Starts [heal], or hands back the one already running. */
    fun check(): Job = checking?.takeIf { it.isActive } ?: run {
        if (!phone.granted()) gaveUp = false
        if (!gaveUp) working.value = true
        scope.launch { runCatching { heal() } }.also { job ->
            checking = job
            job.invokeOnCompletion { working.value = false }
        }
    }

    suspend fun heal() {
        // Before he has let the app listen or finished setup, there is nothing to look after.
        if (phone.granted() || phone.wanted()) phone.arm()
        // Just after the process starts Android is often still binding, so it is given a moment first.
        if (phone.granted() && !phone.connected() && !comes(GRACE_MILLIS)) {
            phone.rebind()
            if (!comes(WAIT_MILLIS) && mayToggle()) {
                toggledAt = clock()
                phone.toggle()
                phone.rebind()
                comes(WAIT_MILLIS)
            }
        }
        report()
    }

    /** The listener is bound. */
    fun connected() {
        gaveUp = false
        phone.warn(null)
        phone.arm()
    }

    private fun mayToggle() = toggledAt.let { it == null || clock() - it >= TOGGLE_GAP_MILLIS }

    private suspend fun comes(within: Long): Boolean {
        var left = within
        while (left > 0 && !phone.connected()) {
            delay(STEP_MILLIS)
            left -= STEP_MILLIS
        }
        return phone.connected()
    }

    private suspend fun report() {
        val wanted = stopped() != null && phone.wanted()
        // Looked at again: it may have connected while the settings were loading.
        phone.warn(stopped().takeIf { wanted })
        if (stopped() == null && phone.wanted()) phone.checkGrants()
        // Taken away and allowed again, it starts afresh.
        gaveUp = stopped() == Stopped.DEAD
    }

    private fun stopped() = when {
        !phone.granted() -> Stopped.NO_ACCESS
        !phone.connected() -> Stopped.DEAD
        else -> null
    }

    private companion object {
        // Together under the ten seconds a broadcast is given.
        const val GRACE_MILLIS = 2_000L
        const val WAIT_MILLIS = 3_000L
        const val STEP_MILLIS = 250L
        const val TOGGLE_GAP_MILLIS = 60 * 60_000L
    }
}

class AndroidGuardPhone(context: Context, private val repository: () -> GuardRepository) : GuardPhone {
    private val context = context.applicationContext
    private val listener = ComponentName(this.context, GuardListenerService::class.java)
    private val notifications get() = context.getSystemService(NotificationManager::class.java)

    override fun granted() = AndroidSystemAccess(context).status().notificationAccess

    override fun connected() = GuardListenerService.connected

    override fun rebind() {
        // In case the process died between the two halves of a toggle.
        if (context.packageManager.getComponentEnabledSetting(listener) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
            set(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        }
        runCatching { NotificationListenerService.requestRebind(listener) }
    }

    /**
     * Access is a setting kept by component name, and Android drops it when the package is removed, not when a component
     * is switched off. It is back on before Android has handled the first change, and DONT_KILL_APP keeps this process.
     */
    override fun toggle() {
        try {
            set(PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
        } finally {
            set(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        }
    }

    private fun set(state: Int) {
        runCatching { context.packageManager.setComponentEnabledSetting(listener, state, PackageManager.DONT_KILL_APP) }
    }

    override suspend fun wanted(): Boolean {
        val repository = repository()
        repository.awaitReady()
        val settings = repository.settings.value.at(System.currentTimeMillis())
        return settings.setupDone && settings.guardOn
    }

    override fun warn(stopped: Stopped?) {
        if (stopped == null) return notifications.cancel(TAG, ID)
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "When the guard stops", NotificationManager.IMPORTANCE_LOW).apply {
                description = "So that it never stops without you knowing"
            },
        )
        val open = PendingIntent.getActivity(
            context, ID, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = if (stopped == Stopped.DEAD) "NotifGuard has stopped" else "NotifGuard lost notification access"
        val text = if (stopped == Stopped.DEAD) "Everyone's notifications ring again. $TURN_AGAIN" else "Everyone's notifications ring again. Tap to give it back."
        val note = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .build()
        // Nothing to be done where notifications are off; Home and the tile still say it.
        runCatching { notifications.notify(TAG, ID, note) }
    }

    override suspend fun checkGrants() {
        val repository = repository()
        // Without the key nobody is known, so nothing can be said to be needed.
        if (repository.locked.value) return
        val settings = repository.settings.value.at(System.currentTimeMillis())
        GrantNotes(context).update(lacking(AndroidSystemAccess(context).status(), repository.contacts.value, settings))
    }

    /** Inexact, so it needs no permission. Each call puts the last one off. */
    override fun arm() {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = PendingIntent.getBroadcast(
            context, REQUEST, Intent(context, WatchdogReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        runCatching { alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + EVERY_MILLIS, intent) }
    }

    private companion object {
        const val TAG = "stopped"
        const val CHANNEL = "stopped"
        const val ID = 2
        const val REQUEST = 1
        const val EVERY_MILLIS = 2 * 60 * 60_000L
    }
}

/** The periodic look, and the one after an update or a restart of the phone: both unbind the listener and drop every alarm. */
class WatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as GuardApp
        val checking = app.watchdog.check()
        val afresh = intent?.action == Intent.ACTION_MY_PACKAGE_REPLACED || intent?.action == Intent.ACTION_BOOT_COMPLETED
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            withTimeoutOrNull(HOLD_MILLIS) {
                if (afresh) {
                    runCatching {
                        val repository = app.graph.repository
                        repository.awaitReady()
                        BackOn.setFor(app, repository.nextBack().first())
                    }
                    runCatching { app.graph.reminders.tick() }
                }
                checking.join()
            }
            pending?.finish()
        }
    }

    private companion object {
        const val HOLD_MILLIS = 9_000L
    }
}
