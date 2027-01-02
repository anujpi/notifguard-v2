package com.anuj.notifguard.service

import android.content.Context
import android.os.SystemClock
import android.provider.Telephony

/** Which app shows his texts. Asked now and then only, as it hardly ever changes. */
class SmsApp(private val context: Context) {
    private var said: String? = null
    private var at: Long? = null

    fun name(): String? {
        val now = SystemClock.elapsedRealtime()
        if (at.let { it == null || now - it > ASK_AGAIN }) {
            said = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
            at = now
        }
        return said
    }

    private companion object {
        const val ASK_AGAIN = 60_000L
    }
}
