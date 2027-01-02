package com.anuj.notifguard.service

import android.app.NotificationManager
import android.os.Looper
import com.anuj.notifguard.MainActivity
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.StoredMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Every way into the app keeps its own extras, whatever else is waiting in the shade. */
@RunWith(RobolectricTestRunner::class)
class OpenIntentsTest {
    @Test
    fun `no note loses its extra to another, or takes one on`() {
        val rig = Rig()
        val manager = rig.context.getSystemService(NotificationManager::class.java)
        shadowOf(manager).setNotificationsEnabled(true)
        // Numbered from 1, which is also what the other notes count from.
        val ids = (1..4).map { i -> runBlocking { rig.repository.saveContact(PRIYA.copy(name = "P$i", handles = emptyList())) } }
        runBlocking {
            rig.repository.addMessages(ids.map { StoredMessage(0, Box.VAULT, it, "com.whatsapp", null, "P", "m$it", it, false, "k") })
        }
        val scope = CoroutineScope(Dispatchers.Main)
        scope.launch { PrivateNotes(rig.context, rig.repository).follow() }
        fun vaults() = shadowOf(manager).allNotifications.map { shadowOf(it.contentIntent).savedIntent }
            .filter { it.hasExtra(MainActivity.VAULT_OF) }
        for (i in 1..200) {
            shadowOf(Looper.getMainLooper()).idle()
            if (vaults().size == ids.size) break
            Thread.sleep(10)
        }
        AndroidLockNote(rig.context).show(1)
        GrantNotes(rig.context).update(Grant.entries.toSet())
        scope.cancel()

        val intents = shadowOf(manager).allNotifications.map { shadowOf(it.contentIntent).savedIntent }
        assertEquals(ids.toSet(), vaults().map { it.getLongExtra(MainActivity.VAULT_OF, 0) }.toSet())
        assertEquals(ids.size, vaults().size)
        assertEquals(ids.size + 1 + Grant.entries.size, intents.map { it.data }.toSet().size)
        intents.forEach { intent ->
            val vault = intent.data.toString().removePrefix("raku://vault/").toLongOrNull()
            assertEquals(vault ?: 0, intent.getLongExtra(MainActivity.VAULT_OF, 0))
        }
    }
}
