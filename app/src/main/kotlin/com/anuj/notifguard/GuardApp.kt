package com.anuj.notifguard

import android.app.Application

open class GuardApp : Application() {
    val graph: RealAppGraph by lazy { createGraph() }

    protected open fun createGraph() = RealAppGraph(this)
}
