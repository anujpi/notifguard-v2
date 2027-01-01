package com.anuj.notifguard.data

/**
 * What has been decrypted, by row id, for as long as somebody is reading: a row's data is never written
 * again and an id is never used twice. Emptied when the last reader goes, so that no words stay in memory.
 */
internal class OpenedRows<T : Any> {
    private val kept = HashMap<Long, T>()
    private var readers = 0

    @Synchronized
    fun hold() {
        readers++
    }

    @Synchronized
    fun release() {
        if (--readers == 0) kept.clear()
    }

    /** Forgets every row but these. */
    @Synchronized
    fun retain(ids: Set<Long>) {
        kept.keys.retainAll(ids)
    }

    /** [open] runs only for a row not seen yet, and outside the lock. A failure is not kept. */
    fun of(id: Long, open: () -> T?): T? = synchronized(this) { kept[id] } ?: open()?.also {
        synchronized(this) { if (readers > 0) kept[id] = it }
    }
}
