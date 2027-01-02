package com.anuj.notifguard.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import androidx.core.app.NotificationCompat
import com.anuj.notifguard.AppGraph
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.R
import com.anuj.notifguard.core.AlertKind
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.ConversationKind
import com.anuj.notifguard.core.Decision
import com.anuj.notifguard.core.ParsedMessage
import com.anuj.notifguard.core.ParsedNotification
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.RawPerson
import com.anuj.notifguard.core.Shade
import com.anuj.notifguard.core.StoreIn
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.core.linkedByNumber
import kotlinx.coroutines.Deferred

class AndroidProofBench(
    context: Context,
    private val graph: AppGraph,
    private val rehearse: (Decision) -> Unit = { (context.applicationContext as GuardApp).graph.processor.rehearse(it) },
) : ProofBench {
    private val context = context.applicationContext
    private val manager = this.context.getSystemService(NotificationManager::class.java)
    private var id = 0

    override fun state(): PhoneState {
        val channel = channel()
        val filter = manager.currentInterruptionFilter
        val settings = graph.repository.settings.value
        return PhoneState(
            access = graph.access.status(),
            ringer = context.getSystemService(AudioManager::class.java).ringerMode,
            disturbOff = filter == NotificationManager.INTERRUPTION_FILTER_ALL || filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN,
            importance = channel?.importance ?: NotificationManager.IMPORTANCE_DEFAULT,
            channelSounds = channel == null || channel.sound != null || channel.shouldVibrate(),
            // Only for those this page may speak of.
            contactsNeeded = graph.repository.contacts.value.any { it.tier != Tier.PRIVATE && it.linkedByNumber },
            guardOn = settings.guardOn && !graph.repository.locked.value,
            bannersOn = settings.bannersOn,
        )
    }

    private fun channel(): NotificationChannel? {
        manager.createNotificationChannel(
            NotificationChannel(ProofLine.CHANNEL, "Proof test", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Only when you press Prove it on this phone"
            },
        )
        return manager.getNotificationChannel(ProofLine.CHANNEL)
    }

    override fun post(): Deferred<String>? {
        if (!manager.areNotificationsEnabled() || channel()?.importance == NotificationManager.IMPORTANCE_NONE) return null
        // A new id each time: the phone may keep an update to an old one quiet.
        val heard = ProofLine.expect(++id)
        val note = NotificationCompat.Builder(context, ProofLine.CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle("NotifGuard test")
            .setContentText("Only a test")
            .setTimeoutAfter(GONE_MILLIS)
            .setLocalOnly(true)
            .build()
        return heard.takeIf { runCatching { manager.notify(ProofLine.TAG, id, note) }.isSuccess }
    }

    override fun alertedAt(key: String): Long = ProofLine.listener?.alertedAt?.invoke(key) ?: 0

    override fun lift(): Boolean = ProofLine.listener?.lift() == true

    override fun restore() {
        ProofLine.listener?.restore()
    }

    override fun disturbed(): Boolean = ProofLine.listener?.disturbed == true

    override fun clear() {
        for (i in 1..id) manager.cancel(ProofLine.TAG, i)
    }

    override fun announce(banner: Boolean) = rehearse(sample(context.packageName, banner))

    private companion object {
        const val GONE_MILLIS = 10_000L
    }
}

/** Somebody made up, with no id, so that nothing is ever filed under them. */
internal fun sample(packageName: String, banner: Boolean): Decision {
    val name = "Sample"
    val text = "This is only a test"
    val raw = RawNotification(key = "proof-sample", packageName = packageName, title = name, text = text)
    val message = ParsedMessage(text, 0, RawPerson(name))
    return Decision(
        shade = Shade.KEEP,
        alert = AlertKind.PICKED,
        showBanner = banner,
        storeIn = StoreIn.NONE,
        contact = Contact(name = name),
        parsed = ParsedNotification(raw, ConversationKind.DIRECT, name, message.sender, listOf(message)),
        newMessages = listOf(message),
        reason = "proof",
    )
}
