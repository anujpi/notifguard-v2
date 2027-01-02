package com.anuj.notifguard.service

import android.content.Context
import android.os.Build
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.NeverRead

/**
 * Asks Android not to hand bank apps' notifications to Raku at all. Android takes the list only while it has none for
 * us, and says nothing back, so what still arrives is noted. Only package names are written down, in the clear.
 */
class BankBlock(context: Context, private val sdk: Int = Build.VERSION.SDK_INT) {
    private val prefs = context.applicationContext.getSharedPreferences("bank_block", Context.MODE_PRIVATE)

    private fun wanted(contacts: List<Contact>, settings: GuardSettings): List<String> {
        if (settings.moneyOut) return emptyList()
        val linked = contacts.flatMap { c -> c.handles.mapNotNull { it.packageName } }.toSet()
        return (NeverRead.moneyApps - settings.allowedPackages - linked).toList()
    }

    private fun set(key: String) = prefs.getStringSet(key, null).orEmpty()

    /** Once for an install. [ask] hands the list to Android. */
    fun connected(contacts: List<Contact>, settings: GuardSettings, now: Long, ask: (List<String>) -> Unit) {
        if (sdk < 31 || prefs.contains(ASKED)) return
        val apps = wanted(contacts, settings)
        if (apps.isEmpty()) return
        runCatching {
            ask(apps)
            prefs.edit().putStringSet(ASKED, apps.toSet()).putLong(AT, now).apply()
        }
    }

    /** A bank app's notification got here all the same. */
    fun arrived(app: String, postTime: Long, contacts: List<Contact>, settings: GuardSettings, ask: (List<String>) -> Unit) {
        if (app !in NeverRead.moneyApps || !prefs.contains(ASKED)) return
        // One that was in the shade before the asking says nothing.
        if (postTime <= prefs.getLong(AT, 0)) return
        if (app !in set(REACHED)) prefs.edit().putStringSet(REACHED, set(REACHED) + app).apply()
        if (app in set(ASKED)) return
        val apps = wanted(contacts, settings)
        if (app !in apps) return
        runCatching {
            ask(apps)
            prefs.edit().putStringSet(ASKED, set(ASKED) + app).apply()
        }
    }

    /** He goes to Android's page to block them, so only what arrives from [now] on counts. */
    fun looked(now: Long) {
        if (prefs.contains(ASKED)) prefs.edit().remove(REACHED).putLong(AT, now).apply()
    }

    /** How bank apps stand, in the words of their row. [label] names an app. */
    fun says(label: (String) -> String): String {
        if (sdk < 31 || !prefs.contains(ASKED)) return "Never read"
        val through = set(REACHED).minOrNull() ?: return "Android was asked to block them"
        return "${label(through)} can still reach Raku"
    }

    private companion object {
        const val ASKED = "asked"
        const val AT = "at"
        const val REACHED = "reached"
    }
}
