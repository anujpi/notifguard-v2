package com.anuj.notifguard.service

import android.app.KeyguardManager
import android.service.quicksettings.TileService

/** Runs [change] at once, or, on a phone locked with a code, only after it has been given: a tile can be tapped by anyone. */
internal fun TileService.unlockFirst(change: () -> Unit) {
    if (isLocked && getSystemService(KeyguardManager::class.java).isDeviceSecure) unlockAndRun(change) else change()
}
