package com.anuj.notifguard.core

/** Remembers what has already been announced, so reposts stay quiet. Thread safe. */
class MessageDeduper(private val capacity: Int = 2000) {
    private val seen = object : LinkedHashMap<String, Long>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>) = size > capacity
    }

    /**
     * Records [id] and says whether it is new. With [expiry], an id last seen more than that long
     * before [now] counts as new again.
     */
    @Synchronized
    fun isNew(id: String, now: Long = 0, expiry: Long = Long.MAX_VALUE): Boolean {
        val last = seen.put(id, now)
        return last == null || now - last > expiry
    }
}
