package com.anuj.notifguard.service

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.anuj.notifguard.ChatOpener

/** Keeps the tap action of recent notifications, so a chat can be opened after its notification is gone. */
class ActionStore(private val context: Context) : ChatOpener {
    private val intents = object : LinkedHashMap<String, PendingIntent>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PendingIntent>) = size > 200
    }

    fun remember(key: String, intent: PendingIntent?) {
        if (intent != null) synchronized(intents) { intents[key] = intent }
    }

    override fun open(notificationKey: String, packageName: String) {
        val intent = synchronized(intents) { intents[notificationKey] }
        if (intent != null && send(intent)) return
        runCatching {
            context.packageManager.getLaunchIntentForPackage(packageName)
                ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    private fun send(intent: PendingIntent): Boolean = runCatching {
        val options = if (Build.VERSION.SDK_INT >= 34) {
            @Suppress("DEPRECATION")
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(
                    if (Build.VERSION.SDK_INT >= 36) ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
                    else ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                )
                .toBundle()
        } else {
            null
        }
        intent.send(context, 0, null, null, null, null, options)
    }.isSuccess
}
