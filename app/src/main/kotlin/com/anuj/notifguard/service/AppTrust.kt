package com.anuj.notifguard.service

import android.app.Notification
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import com.anuj.notifguard.core.AppNames

/**
 * Whether an app that goes by the name of one Raku knows is likely to be it. Anybody can build an app called
 * "com.discord", and Android installs it where the real one isn't. What came with the phone or from a store is taken for
 * real; anything else has to have been linked by hand before a name in it counts.
 */
class AppTrust(private val context: Context) {
    private class Said(val doubted: Boolean, val at: Long)

    private val asked = HashMap<String, Said>()

    fun doubted(sbn: StatusBarNotification): Boolean {
        val app = sbn.packageName
        if (app !in known) return false
        val now = SystemClock.elapsedRealtime()
        asked[app]?.takeIf { now - it.at < ASK_AGAIN }?.let { return it.doubted }
        return runCatching { look(sbn) }.getOrDefault(false).also { asked[app] = Said(it, now) }
    }

    private fun look(sbn: StatusBarNotification): Boolean {
        val packages = context.packageManager
        // Android writes this into every notification itself, over whatever the app put there.
        @Suppress("DEPRECATION")
        val info = runCatching { sbn.notification.extras.getParcelable<ApplicationInfo>(APP_INFO) }.getOrNull()?.takeIf { it.packageName == sbn.packageName }
            ?: runCatching { packages.getApplicationInfo(sbn.packageName, 0) }.getOrNull() ?: return false
        if (info.system) return false
        @Suppress("DEPRECATION")
        val from = runCatching {
            if (Build.VERSION.SDK_INT < 30) packages.getInstallerPackageName(sbn.packageName)
            // Who really asked for it. The other name an installer may choose.
            else packages.getInstallSourceInfo(sbn.packageName).initiatingPackageName
        }.getOrNull() ?: return true
        // A store that came with the phone, or what moved the apps over from the old one; not a file he opened.
        if (by(from, "packageinstaller") || from == "com.android.shell") return true
        return !runCatching { packages.getApplicationInfo(from, 0).system }.getOrDefault(false)
    }

    private fun by(name: String, part: String) = name.substringAfterLast('.') == part

    private val ApplicationInfo.system get() = flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0

    private companion object {
        /** Notification.EXTRA_BUILDER_APPLICATION_INFO, which isn't public. */
        const val APP_INFO = "android.appInfo"
        const val ASK_AGAIN = 60_000L
        val known = AppNames.social + AppNames.sms + AppNames.mail
    }
}
