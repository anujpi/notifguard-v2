package com.anuj.notifguard.service

import android.content.Context
import com.anuj.notifguard.core.UrgentKeys
import com.anuj.notifguard.data.Crypto

/** The last few, as keyed hashes: a notification's key can hold a number. Without the key nothing is kept or found. */
class KeptUrgentKeys(context: Context, private val crypto: Crypto) : UrgentKeys {
    private val prefs by lazy { context.getSharedPreferences("urgent", Context.MODE_PRIVATE) }

    private fun kept() = prefs.getString(KEYS, null)?.split(' ').orEmpty()

    private fun hash(key: String) = runCatching { crypto.fingerprint("urgent|$key") }.getOrNull()

    override fun add(key: String) {
        val hash = hash(key) ?: return
        prefs.edit().putString(KEYS, (kept() - hash + hash).takeLast(KEPT).joinToString(" ")).apply()
    }

    override fun contains(key: String): Boolean = hash(key)?.let { it in kept() } == true

    private companion object {
        const val KEYS = "keys"
        const val KEPT = 20
    }
}
