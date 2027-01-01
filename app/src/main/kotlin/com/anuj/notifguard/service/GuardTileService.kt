package com.anuj.notifguard.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.anuj.notifguard.GuardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Quick settings switch for the guard. */
class GuardTileService : TileService() {
    private val repository get() = (application as GuardApp).graph.repository
    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        scope?.cancel()
        scope = MainScope().also { it.launch { repository.settings.collect { s -> show(s.guardOn) } } }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
    }

    override fun onClick() {
        // Outlives the tile, which may stop listening as soon as the panel closes.
        CoroutineScope(Job() + Dispatchers.Main.immediate).launch {
            repository.updateSettings { it.copy(guardOn = !it.guardOn) }
            show(repository.settings.value.guardOn)
        }
    }

    private fun show(on: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "NotifGuard"
        tile.updateTile()
    }
}
