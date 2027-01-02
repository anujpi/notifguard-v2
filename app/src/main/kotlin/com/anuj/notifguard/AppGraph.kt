package com.anuj.notifguard

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import android.graphics.Bitmap
import android.content.Intent
import com.anuj.notifguard.service.Updates
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.data.Chat
import com.anuj.notifguard.data.GuardRepository
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.data.chat
import com.anuj.notifguard.overlay.BannerPresenter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/** Everything the UI and the service share. One instance, owned by GuardApp. */
interface AppGraph {
    val repository: GuardRepository
    val access: SystemAccess
    val banners: BannerPresenter
    val chats: ChatOpener
    val pings: PingPlayer
    val updates: Updates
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
    /** Needed only for "Ping again if I miss it" to be on time. */
    val onTime: Boolean = true,
    /** Granted and not connected, but it may only be binding still. */
    val connecting: Boolean = false,
) {
    /** False means nobody is being kept quiet, whatever the guard switch says. */
    val guards: Boolean get() = notificationAccess && (listenerConnected || connecting)
}

/** What to do about a listener that Android dropped. Home, setup and the notice say it in the same words. */
const val TURN_AGAIN = "Turn notification access off and on again."

data class InstalledApp(val packageName: String, val label: String)

interface SystemAccess {
    /** Cheap; call again on every resume. */
    fun status(): AccessStatus
    /** Fires when [status] may have changed with nobody leaving the page. */
    val changes: Flow<Unit> get() = emptyFlow()
    fun notificationAccessIntent(): Intent
    /** App info, where Android 13+ hides "Allow restricted settings" for sideloaded apps. */
    fun appInfoIntent(): Intent
    fun overlayIntent(): Intent
    fun batteryIntent(): Intent
    /** Android 12 and newer: "Alarms & reminders". */
    fun alarmsIntent(): Intent
    /** Samsung's "Never sleeping apps" list; null on other phones. */
    fun neverSleepingIntent(): Intent?
    /** The other app's notification settings, to switch off its popup and lock-screen content. */
    fun notificationSettingsIntent(packageName: String): Intent
    /** Launchable apps, sorted by label. */
    fun launchableApps(): List<InstalledApp>
    /** That app's own icon, [side] pixels square, or null if it is gone. Slow; not for the main thread. */
    fun appIcon(packageName: String, side: Int): Bitmap?
    /** How bank apps stand with Raku, in the words of their row. */
    fun bankApps(): String = "Never read"
    /** He is on his way to Android's page to block them. */
    fun blockingBanks() {}
}

interface ChatOpener {
    /**
     * Opens the chat behind a notification. Once its own action is gone, [link] leads to the chat where one is known,
     * and failing that the app is opened. Returns which of these it was.
     */
    fun open(notificationKey: String, packageName: String, link: String? = null): Opened

    /** The chats that can be answered from here, which needs the answer their app itself offered on its notification. */
    val answerable: StateFlow<Set<Chat>>

    /** The notification [key], as posted at [postTime], was about [chat]. */
    fun heard(key: String, postTime: Long, chat: Chat)

    /** Hands [text] to the app to send. False if it would not take it, and then it is no longer [answerable]. */
    fun reply(chat: Chat, text: String): Boolean
}

/** Answers [to], and keeps what was said beside it. */
suspend fun AppGraph.answer(to: StoredMessage, text: String): Boolean {
    val chat = to.chat ?: return false
    if (!chats.reply(chat, text)) return false
    // It is sent, so it is kept too, even if he is leaving the page.
    withContext(NonCancellable) {
        repository.addMessages(listOf(to.copy(id = 0, senderName = "You", text = text, time = System.currentTimeMillis(), read = true, mine = true)))
        repository.markRead(to.box, chat)
    }
    return true
}

/** [said] goes into the debug log, so it names nobody. */
enum class Opened(val said: String) {
    ACTION("sent the notification's own action"),
    LINK("opened the chat by its link, the notification's action being gone"),
    APP("only opened the app, the notification's action being gone"),
    NOTHING("nothing could be opened");

    /** The chat itself, not just its app. A sent action is taken to have arrived: Android does not say. */
    val reachedChat: Boolean get() = this == ACTION || this == LINK
}

interface PingPlayer {
    /** Plays the contact's sound and vibration, respecting silent, vibrate and Do Not Disturb. */
    fun ping(contact: Contact)
    fun pingDefault()

    /** What they will sound and feel like, at once: he is choosing it. */
    fun preview(contact: Contact) = ping(contact)

    /** Why no sound can be heard right now, or null when one can. */
    val quiet: String? get() = null

    /** What came of the last ping, once, for the debug log. It names nobody. */
    fun takeSaid(): Deferred<String>? = null

    /** Rings as an alarm for a while, where the phone would otherwise have stayed quiet. [key] is what asked for it. */
    fun ringThrough(key: String) {}

    /** Stops that, if [key] is what asked for it, or whatever asked when null. */
    fun hush(key: String? = null) {}

    /** On a call, ringing not included. */
    val inCall: Boolean get() = false
}
