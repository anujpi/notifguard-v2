package com.anuj.notifguard.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.endMode
import com.anuj.notifguard.core.modeAt
import com.anuj.notifguard.core.startUsual
import com.anuj.notifguard.ui.clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Quick settings switch for modes: starts the last one used for its usual length, or ends the one that is on. */
class ModeTileService : TileService() {
    private val repository get() = (application as GuardApp).graph.repository
    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        scope?.cancel()
        scope = MainScope().also {
            it.launch {
                repository.settings.collectLatest { settings ->
                    // It may end while he is looking.
                    while (true) {
                        show(settings)
                        delay(20_000)
                    }
                }
            }
        }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
    }

    override fun onClick() = unlockFirst {
        // Outlives the tile, which may stop listening as soon as the panel closes.
        CoroutineScope(Job() + Dispatchers.Main.immediate).launch {
            val now = System.currentTimeMillis()
            repository.updateSettings { if (it.guardOn && it.modeAt(now) != null) it.endMode(now) else it.startUsual(now) }
            show(repository.settings.value)
        }
    }

    private fun show(settings: GuardSettings) {
        val tile = qsTile ?: return
        // With the guard off a mode holds nothing back, so none is claimed.
        val on = settings.modeAt(System.currentTimeMillis())?.takeIf { settings.guardOn }
        tile.state = if (on != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = (on?.mode ?: settings.lastMode).label
        tile.subtitle = on?.let { "Until ${clock(it.until)}" }
        tile.updateTile()
    }
}
