package com.anuj.notifguard.service

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.AccessStatus
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GrantsTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val manager = app.getSystemService(NotificationManager::class.java)

    private val none = AccessStatus(true, true, overlay = false, unrestrictedBattery = false, contacts = false, notifications = false)
    private val byNumber = RAHUL.copy(handles = listOf(Handle(null, HandleType.PHONE, "9876543210")))

    private fun titles() = shadowOf(manager).allNotifications.map { it.extras.getString(Notification.EXTRA_TITLE) }

    @Test
    fun `only what a contact or a setting needs is missed`() {
        assertEquals(setOf(Grant.BATTERY), lacking(none, emptyList(), GuardSettings()))
        assertEquals(setOf(Grant.BATTERY, Grant.OVERLAY), lacking(none, listOf(RAHUL), GuardSettings()))
        assertEquals(setOf(Grant.BATTERY), lacking(none, listOf(RAHUL), GuardSettings(bannersOn = false)))
        assertEquals(setOf(Grant.BATTERY, Grant.CONTACTS), lacking(none, listOf(byNumber), GuardSettings(bannersOn = false)))
        assertEquals(setOf(Grant.BATTERY, Grant.OVERLAY, Grant.NOTIFICATIONS), lacking(none, listOf(PRIYA.copy(handles = emptyList())), GuardSettings(bannersOn = false)))
        assertEquals(
            setOf(Grant.BATTERY, Grant.OVERLAY),
            lacking(none, listOf(PRIYA.copy(handles = emptyList())), GuardSettings(privateInShade = false, privateOnLock = false)),
        )
        assertEquals(setOf(Grant.BATTERY), lacking(none, listOf(byNumber.copy(enabled = false)), GuardSettings()))
    }

    @Test
    fun `each loss is said once, and again after it was given back`() {
        val notes = GrantNotes(app)
        notes.update(setOf(Grant.CONTACTS))
        assertEquals(listOf(Grant.CONTACTS.title), titles())
        manager.cancelAll()
        notes.update(setOf(Grant.CONTACTS))
        assertTrue(titles().isEmpty())
        notes.update(emptySet())
        notes.update(setOf(Grant.CONTACTS))
        assertEquals(listOf(Grant.CONTACTS.title), titles())
        notes.update(emptySet())
        assertTrue("taken back once it is given", titles().isEmpty())
    }

    @Test
    fun `one that could not be posted is tried again`() {
        val notes = GrantNotes(app)
        shadowOf(manager).setNotificationsEnabled(false)
        notes.update(setOf(Grant.OVERLAY))
        shadowOf(manager).setNotificationsEnabled(true)
        notes.update(setOf(Grant.OVERLAY))
        assertEquals(listOf(Grant.OVERLAY.title), titles())
    }

    @Test
    fun `the watchdog looks at the grants only while the guard runs`() = runTest {
        var looked = 0
        var bound = true
        val phone = object : GuardPhone {
            override fun granted() = true
            override fun connected() = bound
            override fun rebind() = Unit
            override fun toggle() = Unit
            override suspend fun wanted() = true
            override fun warn(stopped: Stopped?) = Unit
            override fun arm() = Unit
            override suspend fun checkGrants() {
                looked++
            }
        }
        Watchdog(phone, { testScheduler.currentTime }, this).heal()
        assertEquals(1, looked)
        bound = false
        Watchdog(phone, { testScheduler.currentTime }, this).heal()
        assertEquals(1, looked)
    }
}
