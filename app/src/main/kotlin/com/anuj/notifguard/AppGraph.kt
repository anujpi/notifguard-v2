package com.anuj.notifguard

import android.graphics.Bitmap
import android.content.Intent
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.overlay.BannerPresenter

/** Everything the UI and the service share. One instance, owned by GuardApp. */
interface AppGraph {
    val repository: GuardRepository
    val access: SystemAccess
    val banners: BannerPresenter
    val chats: ChatOpener
    val pings: PingPlayer
}

data class AccessStatus(
    val notificationAccess: Boolean,
    /** Granted is not enough: Samsung may have stopped the listener. */
    val listenerConnected: Boolean,
    val overlay: Boolean,
    val unrestrictedBattery: Boolean,
    /** Needed only to match people linked by phone number. */
    val contacts: Boolean = true,
    /** Needed only for what is left in the shade for private messages. */
    val notifications: Boolean = true,
) {
    /** False means nobody is being kept quiet, whatever the guard switch says. */
    val guards: Boolean get() = notificationAccess && listenerConnected
}

data class InstalledApp(val packageName: String, val label: String)

interface SystemAccess {
    /** Cheap; call again on every resume. */
    fun status(): AccessStatus
    fun notificationAccessIntent(): Intent
    /** App info, where Android 13+ hides "Allow restricted settings" for sideloaded apps. */
    fun appInfoIntent(): Intent
    fun overlayIntent(): Intent
    fun batteryIntent(): Intent
    /** Samsung's "Never sleeping apps" list; null on other phones. */
    fun neverSleepingIntent(): Intent?
    /** The other app's notification settings, to switch off its popup and lock-screen content. */
    fun notificationSettingsIntent(packageName: String): Intent
    /** Launchable apps, sorted by label. */
    fun launchableApps(): List<InstalledApp>
    /** That app's own icon, [side] pixels square, or null if it is gone. Slow; not for the main thread. */
    fun appIcon(packageName: String, side: Int): Bitmap?
}

interface ChatOpener {
    /** Opens the chat behind a notification, or just the app once that link is gone. */
    fun open(notificationKey: String, packageName: String)
}

interface PingPlayer {
    /** Plays the contact's sound and vibration, respecting silent, vibrate and Do Not Disturb. */
    fun ping(contact: Contact)
    fun pingDefault()
}
