package com.anuj.notifguard

import android.app.Application
import com.anuj.notifguard.service.AndroidGuardPhone
import com.anuj.notifguard.service.Flight
import com.anuj.notifguard.service.GuardState
import com.anuj.notifguard.service.Watchdog
import com.anuj.notifguard.ui.GraphOwner

open class GuardApp : Application(), GraphOwner {
    override val graph: RealAppGraph by lazy { createGraph() }

    val watchdog by lazy { Watchdog(AndroidGuardPhone(this) { graph.repository }, working = GuardState.working) }

    override fun onCreate() {
        super.onCreate()
        Flight.install(this)
        watchdog.check()
    }

    protected open fun createGraph() = RealAppGraph(this)
}
