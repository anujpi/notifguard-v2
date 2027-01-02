package com.anuj.notifguard.service

import android.app.Notification
import android.service.notification.StatusBarNotification
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.NeverRead
import com.anuj.notifguard.core.RawNotification

/** Settles whether a notification may be read at all, before anything of it is copied. */
class ReadGate(private val smsApp: () -> String? = { null }, private val contacts: () -> List<Contact>) {
    fun closed(sbn: StatusBarNotification): Boolean {
        val app = sbn.packageName
        val sms = app == smsApp()
        // The sender's name says whose an SMS or a mail is. Of a bank app not even that is looked at.
        val title = if (sms || app in AppNames.texts || app in AppNames.mail) runCatching { sbn.notification.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString() }.getOrNull() else null
        return NeverRead.holds(app, title, contacts(), sms)
    }

    /** What is known of a closed one: enough to count it among its bundle, and no word of it. */
    fun bare(sbn: StatusBarNotification, importance: Int): RawNotification {
        val n = sbn.notification
        return RawNotification(
            key = sbn.key,
            packageName = sbn.packageName,
            id = sbn.id,
            tag = sbn.tag,
            postTime = sbn.postTime,
            category = n.category,
            channelId = runCatching { n.channelId }.getOrNull(),
            groupKey = sbn.groupKey,
            isGroupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            isOngoing = n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0,
            isClearable = sbn.isClearable,
            onlyAlertOnce = n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0,
            importance = importance,
            unread = true,
        )
    }
}
