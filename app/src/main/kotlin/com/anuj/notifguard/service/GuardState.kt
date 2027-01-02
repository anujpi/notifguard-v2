package com.anuj.notifguard.service

import kotlinx.coroutines.flow.MutableStateFlow

/** What the guard's parts know of the listener, for whoever is looking at it. */
object GuardState {
    /** Android has the listener bound. */
    val connected = MutableStateFlow(false)

    /** The watchdog is still trying to get it. */
    val working = MutableStateFlow(false)
}
