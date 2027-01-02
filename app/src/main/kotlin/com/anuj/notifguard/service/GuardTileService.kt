package com.anuj.notifguard.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.MainActivity
import com.anuj.notifguard.data.Box
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Quick settings switch for the guard. It says "Stopped" when the guard is on but can't work. */
class GuardTileService : TileService() {
    private val app get() = application as GuardApp
    private val repository get() = app.graph.repository
    private var scope: CoroutineScope? = null
    /** Unread in the Quiet box: a count the database keeps, so nothing is decrypted for it. */
    private var unread = 0

    override fun onStartListening() {
        val checking = app.watchdog.check()
        scope?.cancel()
        scope = MainScope().also {
            it.launch { repository.settings.collect { s -> show(s.guardOn) } }
            it.launch {
                repository.unreadCount(Box.QUIET).collect { count ->
                    unread = count
                    show(repository.settings.value.guardOn)
                }
            }
            it.launch {
                checking.join()
                show(repository.settings.value.guardOn)
            }
        }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
    }

    override fun onClick() {
        // He means to have it working, not to switch it off.
        if (stopped(repository.settings.value.guardOn)) return open()
        // Switching it on takes nothing away, so that needs no code.
        if (repository.settings.value.guardOn) unlockFirst { switch(false) } else switch(true)
    }

    private fun switch(on: Boolean) {
        // Outlives the tile, which may stop listening as soon as the panel closes.
        CoroutineScope(Job() + Dispatchers.Main.immediate).launch {
            repository.updateSettings { it.guard(on) }
            show(repository.settings.value.guardOn)
        }
    }

    /** While the watchdog is still at it the listener may only be binding. */
    private fun stopped(on: Boolean): Boolean {
        if (!on) return false
        val status = app.graph.access.status()
        return !status.notificationAccess || !status.listenerConnected && !app.watchdog.busy
    }

    private fun show(on: Boolean) {
        val tile = qsTile ?: return
        val stopped = stopped(on)
        tile.state = if (on && !stopped) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Raku"
        tile.subtitle = when {
            stopped -> "Stopped"
            on && unread > 0 -> "$unread new in Quiet box"
            else -> null
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun open() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
