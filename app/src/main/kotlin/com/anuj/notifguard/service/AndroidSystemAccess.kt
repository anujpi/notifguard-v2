package com.anuj.notifguard.service

import androidx.core.graphics.drawable.toBitmap
import android.graphics.Bitmap
import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.anuj.notifguard.AccessStatus
import com.anuj.notifguard.InstalledApp
import com.anuj.notifguard.SystemAccess
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class AndroidSystemAccess(private val context: Context) : SystemAccess {
    private val self get() = Uri.fromParts("package", context.packageName, null)

    override val changes: Flow<Unit> = combine(GuardState.connected, GuardState.working) { _, _ -> }

    override fun status(): AccessStatus {
        val granted = context.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(context, GuardListenerService::class.java))
        val connected = GuardListenerService.connected
        return AccessStatus(
            notificationAccess = granted,
            listenerConnected = connected,
            connecting = granted && !connected && GuardState.working.value,
            overlay = Settings.canDrawOverlays(context),
            unrestrictedBattery = context.getSystemService(PowerManager::class.java)
                .isIgnoringBatteryOptimizations(context.packageName),
            contacts = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED,
            notifications = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
            onTime = PingAgain.onTime(context),
        )
    }

    // Android 11 can open our own switch. Older ones only have the list of every app.
    override fun notificationAccessIntent() =
        if (Build.VERSION.SDK_INT < 30) Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        else Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
            ComponentName(context, GuardListenerService::class.java).flattenToString(),
        )

    override fun appInfoIntent() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self)

    override fun overlayIntent() = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, self)

    override fun batteryIntent() = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, self)

    // The name of what Android 12 added; older ones never ask for it.
    override fun alarmsIntent() = Intent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM", self)

    override fun neverSleepingIntent(): Intent? =
        Intent("com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY")
            .setPackage("com.samsung.android.lool")
            .putExtra("activity_type", 2)
            .takeIf { context.packageManager.resolveActivity(it, 0) != null }

    override fun notificationSettingsIntent(packageName: String) =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)

    // Reading a label opens that app's file, so each is read once.
    private val labels = ConcurrentHashMap<String, String>()

    override fun launchableApps(): List<InstalledApp> {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val packages = context.packageManager
        return packages.queryIntentActivities(launcher, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { InstalledApp(it.activityInfo.packageName, labels.getOrPut(it.activityInfo.packageName) { it.loadLabel(packages).toString() }) }
            .sortedBy { it.label.lowercase() }
    }

    override fun blockingBanks() = BankBlock(context).looked(System.currentTimeMillis())

    override fun bankApps(): String = BankBlock(context).says { app ->
        val packages = context.packageManager
        runCatching { packages.getApplicationLabel(packages.getApplicationInfo(app, 0)).toString() }.getOrDefault("A bank app")
    }

    override fun appIcon(packageName: String, side: Int): Bitmap? =
        runCatching { context.packageManager.getApplicationIcon(packageName).toBitmap(side, side) }.getOrNull()
}
