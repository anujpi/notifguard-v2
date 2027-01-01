package com.anuj.notifguard

import android.app.Application
import com.anuj.notifguard.ui.GraphOwner

open class GuardApp : Application(), GraphOwner {
    override val graph: RealAppGraph by lazy { createGraph() }

    protected open fun createGraph() = RealAppGraph(this)
}
