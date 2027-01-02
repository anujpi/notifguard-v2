package com.anuj.notifguard.core

import java.math.BigInteger
import java.security.MessageDigest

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
        val last = seen.put(short(id), now)
        return last == null || now - last > expiry
    }

    /** Thousands of whole messages would fill the memory, so of a long one only its digest is kept. */
    private fun short(id: String) = if (id.length <= LONG) id else
        BigInteger(1, MessageDigest.getInstance("SHA-256").digest(id.toByteArray())).toString(36)

    private companion object {
        const val LONG = 128
    }
}
