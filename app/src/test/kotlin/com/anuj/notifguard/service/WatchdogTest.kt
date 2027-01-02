package com.anuj.notifguard.service

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakePhone : GuardPhone {
    var access = true
    var bound = false
    var counted = true
    /** What it takes to get the listener back. */
    var answersRebind = false
    var answersToggle = false
    var rebinds = 0
    var toggles = 0
    var armed = 0
    var warning: Stopped? = null

    override fun granted() = access
    override fun connected() = bound
    override fun rebind() {
        rebinds++
        if (answersRebind) bound = true
    }

    override fun toggle() {
        toggles++
        if (answersToggle) answersRebind = true
    }

    override suspend fun wanted() = counted
    override fun warn(stopped: Stopped?) {
        warning = stopped
    }

    override fun arm() {
        armed++
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class WatchdogTest {
    private val phone = FakePhone()

    private fun TestScope.watchdog() = Watchdog(phone, { currentTime }, this)

    @Test
    fun `a listener that is there is left alone`() = runTest {
        phone.bound = true
        watchdog().heal()
        assertEquals(0, phone.rebinds + phone.toggles)
        assertNull(phone.warning)
        assertEquals("it looks again later", 1, phone.armed)
    }

    @Test
    fun `one that is still binding is given a moment`() = runTest {
        val watchdog = watchdog()
        launch {
            delay(1_000)
            phone.bound = true
        }
        watchdog.heal()
        assertEquals(0, phone.rebinds + phone.toggles)
        assertNull(phone.warning)
    }

    @Test
    fun `asking again is enough when it works`() = runTest {
        phone.answersRebind = true
        watchdog().heal()
        assertEquals(1, phone.rebinds)
        assertEquals(0, phone.toggles)
        assertNull(phone.warning)
    }

    @Test
    fun `the component is switched off and on when asking does nothing`() = runTest {
        phone.answersToggle = true
        watchdog().heal()
        assertEquals(1, phone.toggles)
        assertTrue(phone.bound)
        assertNull(phone.warning)
    }

    @Test
    fun `it says so when nothing helps, and toggles at most once an hour`() = runTest {
        val watchdog = watchdog()
        watchdog.heal()
        assertEquals(Stopped.DEAD, phone.warning)
        watchdog.heal()
        assertEquals(1, phone.toggles)
        delay(60 * 60_000L)
        watchdog.heal()
        assertEquals(2, phone.toggles)
    }

    @Test
    fun `without access nothing is poked and it says what is wrong`() = runTest {
        phone.access = false
        watchdog().heal()
        assertEquals(0, phone.rebinds + phone.toggles)
        assertEquals(Stopped.NO_ACCESS, phone.warning)
    }

    @Test
    fun `nothing is said while the guard is off or not set up, but it is still healed`() = runTest {
        phone.counted = false
        watchdog().heal()
        assertNull(phone.warning)
        assertEquals(1, phone.toggles)
    }

    @Test
    fun `no alarm before there is anything to look after, but one to keep saying access is gone`() = runTest {
        phone.access = false
        phone.counted = false
        watchdog().heal()
        assertEquals(0, phone.armed)
        phone.counted = true
        watchdog().heal()
        assertEquals(1, phone.armed)
    }

    @Test
    fun `the warning goes once it connects`() = runTest {
        val watchdog = watchdog()
        watchdog.heal()
        phone.bound = true
        watchdog.connected()
        assertNull(phone.warning)
    }

    @Test
    fun `checks that come together are one`() = runTest {
        val watchdog = Watchdog(phone, { currentTime }, kotlinx.coroutines.CoroutineScope(StandardTestDispatcher(testScheduler)))
        val first = watchdog.check()
        assertTrue(watchdog.busy)
        assertSame(first, watchdog.check())
        advanceUntilIdle()
        assertFalse(watchdog.busy)
        assertEquals(1, phone.toggles)
    }

    @Test
    fun `it is working while it checks, and not once it has given up until it connects`() = runTest {
        val working = MutableStateFlow(false)
        val watchdog = Watchdog(phone, { currentTime }, kotlinx.coroutines.CoroutineScope(StandardTestDispatcher(testScheduler)), working)
        watchdog.check()
        assertTrue(working.value)
        advanceUntilIdle()
        assertFalse(working.value)
        assertEquals(Stopped.DEAD, phone.warning)
        watchdog.check()
        assertTrue("the tile still waits for it", watchdog.busy)
        assertFalse("Home keeps saying it stopped", working.value)
        advanceUntilIdle()
        assertFalse(working.value)
        phone.bound = true
        watchdog.connected()
        phone.bound = false
        watchdog.check()
        assertTrue("dropped again, it is worth waiting for", working.value)
        advanceUntilIdle()
        assertFalse(working.value)
    }

    @Test
    fun `access taken away and given again is a fresh start`() = runTest {
        val working = MutableStateFlow(false)
        val watchdog = Watchdog(phone, { currentTime }, kotlinx.coroutines.CoroutineScope(StandardTestDispatcher(testScheduler)), working)
        watchdog.check()
        advanceUntilIdle()
        phone.access = false
        watchdog.check()
        advanceUntilIdle()
        phone.access = true
        watchdog.check()
        assertTrue(working.value)
        advanceUntilIdle()
    }

    @Test
    fun `a check that ends with the listener back leaves nothing working`() = runTest {
        phone.answersRebind = true
        val working = MutableStateFlow(false)
        Watchdog(phone, { currentTime }, kotlinx.coroutines.CoroutineScope(StandardTestDispatcher(testScheduler)), working).check()
        advanceUntilIdle()
        assertFalse(working.value)
        assertNull(phone.warning)
    }
}
