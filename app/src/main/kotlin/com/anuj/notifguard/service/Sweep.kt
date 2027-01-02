package com.anuj.notifguard.service

import com.anuj.notifguard.core.RawNotification

/**
 * The shade for one pass over all of it: read once, and not again for every summary. Removals are taken out of what
 * was read, and [stale] has it read afresh once something new has arrived.
 */
class Snapshot(private val live: ShadeControl) : ShadeControl by live {
    private var held: List<RawNotification>? = null

    override fun active(): List<RawNotification> = held ?: live.active().also { held = it }

    override fun cancel(key: String) {
        live.cancel(key)
        held = held?.filterNot { it.key == key }
    }

    fun stale() {
        held = null
    }
}
