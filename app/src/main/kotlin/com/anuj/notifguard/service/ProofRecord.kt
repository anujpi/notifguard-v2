package com.anuj.notifguard.service

import android.content.Context
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** When the last proof was and how it went, in words that name nobody. */
class ProofRecord(context: Context) {
    private val prefs = context.getSharedPreferences("proof", Context.MODE_PRIVATE)

    fun save(summary: String, time: Long = System.currentTimeMillis()) {
        prefs.edit().putLong("time", time).putString("summary", summary).apply()
    }

    fun line(): String? {
        val summary = prefs.getString("summary", null) ?: return null
        val day = Instant.ofEpochMilli(prefs.getLong("time", 0)).atZone(ZoneId.systemDefault())
        return "Last proved ${DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH).format(day)}, $summary"
    }
}
