package com.anuj.notifguard.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.anuj.notifguard.GuardApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Wakes the phone when something that was off for a while comes back on, so that the first message after it is guarded already. */
class BackOn : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val repository = (context.applicationContext as GuardApp).graph.repository
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            runCatching {
                repository.awaitReady()
                repository.plugBack(System.currentTimeMillis())
            }
            pending?.finish()
        }
    }

    companion object {
        /** Android may be some minutes late with this. Whatever arrives in between is judged by the clock. */
        fun setFor(context: Context, at: Long?) {
            val alarms = context.getSystemService(AlarmManager::class.java) ?: return
            val intent = PendingIntent.getBroadcast(context, 0, Intent(context, BackOn::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            if (at == null) alarms.cancel(intent) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }
}
