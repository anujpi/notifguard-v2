package com.anuj.notifguard.service

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FlightTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    // A Saturday.
    private val now = at(2, 16, 0)

    private fun at(day: Int, hour: Int, minute: Int) =
        ZonedDateTime.of(2027, 1, day, hour, minute, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()

    private fun line(vararg stops: Stop, unrestricted: Boolean = false) = Flight.line(stops.toList(), unrestricted, now, ZoneOffset.UTC)

    @Test
    fun `the record holds the kind and our own lines, and never what was said`() {
        val flight = Flight(app.filesDir)
        val cause = IllegalStateException("Priya says hello")
        cause.stackTrace = arrayOf(
            StackTraceElement("android.os.Handler", "dispatch", "Handler.java", 1),
            StackTraceElement("com.anuj.notifguard.service.GuardProcessor", "handle", "GuardProcessor.kt", 42),
        )
        flight.record(RuntimeException("Priya again", cause), fatal = true, time = 123)
        val entry = flight.entries().single()
        assertEquals(123L, entry.time)
        assertTrue(entry.fatal)
        assertEquals("java.lang.IllegalStateException", entry.kind)
        assertEquals("service.GuardProcessor.handle:42", entry.frames.first())
        val written = java.io.File(app.filesDir, "flight.log").readText()
        assertFalse(written.contains("Priya"))
        assertFalse(written.contains("android.os"))
    }

    @Test
    fun `the record does not grow without end`() {
        val flight = Flight(app.filesDir)
        repeat(50) { flight.record(Exception(), time = it.toLong()) }
        assertEquals(30, flight.entries().size)
        assertEquals(49L, flight.entries().last().time)
    }

    @Test
    fun `a crash is written down and still handed on`() {
        var handed: Throwable? = null
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> handed = error }
        try {
            Flight.install(app)
            val error = ArithmeticException()
            Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), error)
            assertEquals(error, handed)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
    }

    @Test
    fun `nothing is said where it never stopped`() = assertNull(line())

    @Test
    fun `the line says since when, how often and when last`() {
        // The 28th of December 2026 is the Monday before.
        val monday = ZonedDateTime.of(2026, 12, 28, 9, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        val said = line(Stop(monday, StopCause.PHONE), Stop(monday + 1, StopCause.PHONE), Stop(at(2, 14, 20), StopCause.PHONE))!!
        assertEquals("Since Monday: stopped 3 times, last at 14:20", said.said)
        assertTrue(said.fix, said.fix.contains("Unrestricted") && said.fix.contains("Never sleeping"))
        assertTrue(said.phone)
        assertEquals("Since yesterday: stopped once, last yesterday at 09:05", line(Stop(at(1, 9, 5), StopCause.FAULT))!!.said)
    }

    @Test
    fun `its own faults are not blamed on the phone`() {
        val said = line(Stop(at(2, 10, 0), StopCause.FAULT))!!
        assertEquals("Today: stopped once, last at 10:00", said.said)
        assertFalse(said.phone)
    }

    @Test
    fun `stops are read from Android, leaving out updates and what he allowed`() {
        val manager = shadowOf(app.getSystemService(ActivityManager::class.java))
        fun exit(reason: Int, time: Long, description: String = "") = manager.addApplicationExitInfo(
            ApplicationExitInfoBuilder.newBuilder().setProcessName(app.packageName).setReason(reason).setTimestamp(time)
                .setDescription(description).build(),
        )
        exit(ApplicationExitInfo.REASON_CRASH, now - 1_000)
        exit(ApplicationExitInfo.REASON_OTHER, now - 2_000)
        exit(ApplicationExitInfo.REASON_PERMISSION_CHANGE, now - 3_000)
        exit(ApplicationExitInfo.REASON_USER_REQUESTED, now - 4_000, "installPackageLI")
        exit(ApplicationExitInfo.REASON_LOW_MEMORY, now - 30L * 24 * 3_600_000)
        assertEquals(listOf(StopCause.PHONE, StopCause.FAULT), Flight.stops(app, now).sortedBy { it.time }.map { it.cause })
    }
}
