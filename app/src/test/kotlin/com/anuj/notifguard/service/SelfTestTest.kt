package com.anuj.notifguard.service

import android.app.NotificationManager
import android.media.AudioManager
import com.anuj.notifguard.AccessStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** A phone that does as told, with a clock that only the test moves. */
class FakeBench : ProofBench {
    var now = 1_000L
    var phone = PhoneState(
        access = AccessStatus(notificationAccess = true, listenerConnected = true, overlay = true, unrestrictedBattery = true),
        ringer = AudioManager.RINGER_MODE_NORMAL, disturbOff = true, importance = NotificationManager.IMPORTANCE_DEFAULT,
        channelSounds = true, contactsNeeded = false, guardOn = true, bannersOn = true,
    )
    var lifted = false
    /** Whether the mute was off, for each test posted. */
    val posts = mutableListOf<Boolean>()
    var lifts = 0
    var arrives = true
    /** Whether the phone says when it made a sound. */
    var tells = true
    /** The mute does nothing. */
    var deaf = false
    var interrupt = false
    var breaks = false
    val announced = mutableListOf<Boolean>()
    var cleared = 0
    private val alerted = HashMap<String, Long>()

    override fun state() = phone
    override fun post(): Deferred<String> {
        if (breaks) error("no")
        posts += lifted
        val key = "k${posts.size}"
        alerted[key] = if (tells && (lifted || deaf)) now else 0
        return CompletableDeferred<String>().also { if (arrives) it.complete(key) }
    }
    override fun alertedAt(key: String) = alerted[key] ?: 0
    override fun lift(): Boolean {
        lifts++
        lifted = true
        return true
    }
    override fun restore() {
        lifted = false
    }
    override fun disturbed() = interrupt
    override fun announce(banner: Boolean) {
        announced += banner
    }
    override fun clear() {
        cleared++
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SelfTestTest {
    private val bench = FakeBench()
    private var report = Report()

    private fun TestScope.test() = SelfTest(bench, clock = { bench.now }, elapsed = { testScheduler.currentTime })
    private suspend fun SelfTest.start() = run { report = it }
    private suspend fun SelfTest.say(yes: Boolean) = answer(report, yes) { report = it }
    private fun of(what: What) = report.checks.single { it.what == what }

    @Test fun `a sound with the mute off and none with it on is a pass`() = runTest {
        test().start()
        assertEquals(listOf(true, false), bench.posts)
        assertEquals(Verdict.PASS, of(What.MUTE).verdict)
        assertEquals(Verdict.PASS, of(What.TRIP).verdict)
        assertEquals("A test reached it in 0 ms", of(What.TRIP).detail)
        assertFalse(bench.lifted)
        assertEquals(Question.PING, report.ask)
        assertEquals(listOf(true), bench.announced)
    }

    @Test fun `a sound with the mute on is a fail`() = runTest {
        bench.deaf = true
        test().start()
        assertEquals(Verdict.FAIL, of(What.MUTE).verdict)
        assertEquals(Fix.ACCESS, of(What.MUTE).fix)
    }

    @Test fun `no time from the phone is couldn't tell, and he is asked about each test`() = runTest {
        bench.tells = false
        val test = test()
        test.start()
        assertEquals(Verdict.UNKNOWN, of(What.MUTE).verdict)
        assertEquals(Question.CONTROL, report.ask)
        assertEquals("only the control has gone", listOf(true), bench.posts)
        assertFalse(bench.lifted)
        assertEquals("the ping waits", emptyList<Boolean>(), bench.announced)

        test.say(true)
        assertEquals(listOf(true, false), bench.posts)
        assertEquals(Question.MUTED, report.ask)
        assertEquals(Verdict.UNKNOWN, of(What.MUTE).verdict)

        test.say(false)
        assertEquals(Verdict.PASS, of(What.MUTE).verdict)
        assertEquals(Question.PING, report.ask)
        test.say(true)
        assertEquals(Verdict.PASS, of(What.PING).verdict)
        assertNull(report.ask)
        assertEquals("all fine", report.summary)
    }

    @Test fun `hearing the second test is a fail`() = runTest {
        bench.tells = false
        val test = test()
        test.start()
        test.say(true)
        test.say(true)
        assertEquals(Verdict.FAIL, of(What.MUTE).verdict)
    }

    @Test fun `hearing nothing with the mute off proves nothing`() = runTest {
        bench.tells = false
        val test = test()
        test.start()
        test.say(false)
        assertEquals(Verdict.UNKNOWN, of(What.MUTE).verdict)
        assertEquals(Fix.SOUND, of(What.MUTE).fix)
        assertEquals(1, bench.posts.size)
        assertEquals(Question.PING, report.ask)
    }

    @Test fun `the mute is back when posting throws`() = runTest {
        bench.breaks = true
        runCatching { test().start() }
        assertEquals(1, bench.lifts)
        assertFalse(bench.lifted)
    }

    @Test fun `the mute is back when the run is cancelled half way`() = runTest {
        bench.arrives = false
        val job = launch { test().start() }
        runCurrent()
        assertEquals(true, bench.lifted)
        job.cancel()
        runCurrent()
        assertFalse(bench.lifted)
    }

    @Test fun `a test that never arrives fails the trip and gives the mute back`() = runTest {
        bench.arrives = false
        val job = launch { test().start() }
        advanceTimeBy(SelfTest.HEAR_MILLIS + 1)
        runCurrent()
        assertFalse(bench.lifted)
        job.join()
        assertEquals(Verdict.FAIL, of(What.TRIP).verdict)
        assertEquals(Verdict.UNKNOWN, of(What.MUTE).verdict)
    }

    @Test fun `somebody else's arriving meanwhile spoils the proof`() = runTest {
        bench.interrupt = true
        test().start()
        assertEquals(Verdict.UNKNOWN, of(What.MUTE).verdict)
        assertEquals(1, bench.posts.size)
    }

    @Test fun `with the guard off the mute is left alone`() = runTest {
        bench.phone = bench.phone.copy(guardOn = false)
        test().start()
        assertEquals(0, bench.lifts)
        assertEquals(Verdict.UNKNOWN, of(What.MUTE).verdict)
        assertEquals(Verdict.PASS, of(What.TRIP).verdict)
    }

    @Test fun `with no listener nothing is posted`() = runTest {
        bench.phone = bench.phone.copy(access = bench.phone.access.copy(listenerConnected = false))
        test().start()
        assertEquals(emptyList<Boolean>(), bench.posts)
        assertEquals(Verdict.FAIL, of(What.ACCESS).verdict)
        assertEquals(Verdict.UNKNOWN, of(What.MUTE).verdict)
    }

    @Test fun `a ping he missed is a fail with somewhere to go`() = runTest {
        bench.phone = bench.phone.copy(disturbOff = false)
        val test = test()
        test.start()
        test.say(false)
        assertEquals(Verdict.FAIL, of(What.PING).verdict)
        assertEquals(Fix.DND, of(What.PING).fix)
        assertEquals("2 to fix", report.summary)
    }

    @Test fun `each grant that is missing says where to put it right`() {
        val bad = bench.phone.copy(
            access = AccessStatus(
                notificationAccess = false, listenerConnected = false, overlay = false, unrestrictedBattery = false,
                contacts = false, notifications = false,
            ),
            ringer = AudioManager.RINGER_MODE_SILENT, disturbOff = false, importance = NotificationManager.IMPORTANCE_NONE,
            contactsNeeded = true,
        )
        val checks = grants(bad)
        assertEquals(List(checks.size) { Verdict.FAIL }, checks.map { it.verdict })
        assertEquals(
            listOf(Fix.ACCESS, Fix.OVERLAY, Fix.NOTIFICATIONS, Fix.BATTERY, Fix.CONTACTS, Fix.SOUND, Fix.DND, Fix.CHANNEL),
            checks.map { it.fix },
        )
    }

    @Test fun `contacts are only checked when somebody needs them, and a lowered channel counts`() {
        assertEquals(emptyList<Check>(), grants(bench.phone).filter { it.what == What.CONTACTS })
        val low = grants(bench.phone.copy(importance = NotificationManager.IMPORTANCE_LOW))
        assertEquals(Verdict.FAIL, low.single { it.what == What.CHANNEL }.verdict)
    }
}
