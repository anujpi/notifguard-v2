package com.anuj.notifguard.service

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Why the app stopped without being asked to. */
enum class StopCause { FAULT, PHONE, MEMORY }

data class Stop(val time: Long, val cause: StopCause)

/** What Settings says of the last days, and how to stop it where the phone is to blame. */
data class StopLine(val said: String, val fix: String, val phone: Boolean)

/**
 * The app's own record of its faults. It holds the time, the kind of error and where in our code it was, and never a
 * message, a name or what an error said, as any of those may quote a notification.
 */
class Flight(dir: File) {
    class Entry(val time: Long, val fatal: Boolean, val kind: String, val frames: List<String>)

    private val file = File(dir, "flight.log")

    @Synchronized
    fun record(error: Throwable, fatal: Boolean = false, time: Long = System.currentTimeMillis()) {
        runCatching {
            val chain = generateSequence(error) { it.cause }.take(8).toList()
            val frames = chain.asReversed().flatMap { it.stackTrace.asList() }
                .filter { it.className.startsWith(OURS) }
                .map { "${it.className.removePrefix(OURS)}.${it.methodName}:${it.lineNumber}" }
                .distinct().take(FRAMES)
            val line = listOf(time, if (fatal) "F" else "H", chain.last().javaClass.name, frames.joinToString(",")).joinToString("\t")
            val kept = (if (file.exists()) file.readLines() else emptyList()).takeLast(KEPT - 1)
            file.writeText((kept + line).joinToString("\n", postfix = "\n"))
        }
    }

    @Synchronized
    fun entries(): List<Entry> = runCatching { file.readLines() }.getOrDefault(emptyList()).mapNotNull { line ->
        val parts = line.split('\t')
        val time = parts.getOrNull(0)?.toLongOrNull()
        if (parts.size != 4 || time == null) null else Entry(time, parts[1] == "F", parts[2], parts[3].split(',').filter { it.isNotEmpty() })
    }

    companion object {
        private const val OURS = "com.anuj.notifguard."
        private const val FRAMES = 12
        private const val KEPT = 30
        private const val WINDOW = 7 * 24 * 60 * 60_000L
        private const val AROUND_UPDATE = 60_000L

        private var installed = false

        fun of(context: Context) = Flight(context.applicationContext.filesDir)

        /** Writes down a crash, and hands it on to whoever handled them before, which ends the process. */
        @Synchronized
        fun install(context: Context) {
            if (installed) return
            installed = true
            val flight = of(context)
            val next = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                flight.record(error, fatal = true)
                next?.uncaughtException(thread, error)
            }
        }

        /** The stops of the last days. Before Android 11 only our own faults are known. */
        fun stops(context: Context, now: Long = System.currentTimeMillis()): List<Stop> {
            val all = if (Build.VERSION.SDK_INT >= 30) exits(context)
            else of(context).entries().filter { it.fatal }.map { Stop(it.time, StopCause.FAULT) }
            return all.filter { now - it.time in 0..WINDOW }
        }

        @RequiresApi(30)
        private fun exits(context: Context): List<Stop> = runCatching {
            val updated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
            context.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(context.packageName, 0, 0)
                .filter { it.processName == context.packageName }
                // Installing an update closes the app too.
                .filterNot { it.timestamp in updated - AROUND_UPDATE..updated + AROUND_UPDATE || it.description.orEmpty().contains("installPackage") }
                .mapNotNull { exit -> cause(exit.reason)?.let { Stop(exit.timestamp, it) } }
        }.getOrDefault(emptyList())

        @RequiresApi(30)
        fun cause(reason: Int): StopCause? = when (reason) {
            ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
            -> StopCause.FAULT
            ApplicationExitInfo.REASON_LOW_MEMORY -> StopCause.MEMORY
            ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_OTHER, ApplicationExitInfo.REASON_SIGNALED,
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE, ApplicationExitInfo.REASON_FREEZER,
            -> StopCause.PHONE
            else -> null
        }

        fun line(context: Context, now: Long = System.currentTimeMillis()): StopLine? {
            val unrestricted = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
            return line(stops(context, now), unrestricted, now)
        }

        fun line(stops: List<Stop>, unrestricted: Boolean, now: Long, zone: ZoneId = ZoneId.systemDefault()): StopLine? {
            if (stops.isEmpty()) return null
            fun at(time: Long) = Instant.ofEpochMilli(time).atZone(zone)
            val today = at(now).toLocalDate()
            fun day(time: Long): String? = when (val date = at(time).toLocalDate()) {
                today -> null
                today.minusDays(1) -> "yesterday"
                else -> date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            }
            val first = day(stops.minOf { it.time })
            val last = stops.maxBy { it.time }
            val lastDay = day(last.time)?.let { if (it == "yesterday") "$it " else "on $it " }.orEmpty()
            val times = if (stops.size == 1) "once" else "${stops.size} times"
            val said = "${first?.let { "Since $it" } ?: "Today"}: stopped $times, last ${lastDay}at ${at(last.time).format(DateTimeFormatter.ofPattern("HH:mm"))}"
            val phone = stops.count { it.cause == StopCause.PHONE }
            val fix = when {
                phone * 2 >= stops.size && !unrestricted -> "The phone closes it to save battery. Set battery use to Unrestricted, and add it to Never sleeping apps."
                phone * 2 >= stops.size -> "The phone closes it. Check that it is in Never sleeping apps."
                stops.count { it.cause == StopCause.MEMORY } * 2 >= stops.size -> "The phone ran short of memory."
                else -> "A fault of its own. It starts again by itself."
            }
            return StopLine(said, fix, phone * 2 >= stops.size)
        }
    }
}
