package com.anuj.notifguard.core

/** Keys of the notifications that got through for trying again, so that a restart doesn't tuck them away. */
interface UrgentKeys {
    fun add(key: String)
    operator fun contains(key: String): Boolean

    companion object {
        /** Keeps nothing: what got through is only known while the process lives. */
        val NONE = object : UrgentKeys {
            override fun add(key: String) = Unit
            override fun contains(key: String) = false
        }
    }
}
