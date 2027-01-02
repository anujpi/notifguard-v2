package com.anuj.notifguard.service

import android.app.NotificationManager
import android.media.AudioManager
import com.anuj.notifguard.AccessStatus
import com.anuj.notifguard.TURN_AGAIN
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

enum class Verdict { PASS, FAIL, UNKNOWN }

/** The page that puts a check right. */
enum class Fix { ACCESS, OVERLAY, NOTIFICATIONS, BATTERY, CONTACTS, SOUND, DND, CHANNEL }

enum class What(val title: String) {
    ACCESS("Notification access"),
    OVERLAY("Banners over other apps"),
    NOTIFICATIONS("NotifGuard's notifications"),
    BATTERY("Battery"),
    CONTACTS("Contacts"),
    RINGER("Ringer"),
    DND("Do Not Disturb"),
    CHANNEL("Test notifications"),
    TRIP("The guard hears"),
    MUTE("Everyone's sounds"),
    PING("Sample ping and banner"),
}

data class Check(val what: What, val verdict: Verdict, val detail: String, val fix: Fix? = null)

/** What only he can tell. */
enum class Question { CONTROL, MUTED, PING }

data class Report(val checks: List<Check> = emptyList(), val ask: Question? = null, val busy: Boolean = false) {
    fun with(check: Check) =
        copy(checks = if (checks.any { it.what == check.what }) checks.map { if (it.what == check.what) check else it } else checks + check)

    /** In the few words Settings has room for. */
    val summary: String
        get() {
            val failed = checks.count { it.verdict == Verdict.FAIL }
            return when {
                failed > 0 -> "$failed to fix"
                checks.any { it.verdict == Verdict.UNKNOWN } -> "some unsure"
                else -> "all fine"
            }
        }
}

/** How the phone stands, before anything is tried. */
data class PhoneState(
    val access: AccessStatus,
    val ringer: Int,
    val disturbOff: Boolean,
    /** Of the test's own channel. */
    val importance: Int,
    val channelSounds: Boolean,
    val contactsNeeded: Boolean,
    /** On, and not locked away: what the mute should be. */
    val guardOn: Boolean,
    val bannersOn: Boolean,
)

/** What [SelfTest] needs of the phone. */
interface ProofBench {
    fun state(): PhoneState

    /** Posts one test notification. Completes with its key when the guard gets it; null if it could not be posted. */
    fun post(): Deferred<String>?

    /** When the phone last made a sound or buzzed for [key], or 0 where it does not say. */
    fun alertedAt(key: String): Long

    /** Lets notifications sound for a few seconds at most. False if the guard isn't there to do it. */
    fun lift(): Boolean
    fun restore()

    /** Something else arrived while they could sound. */
    fun disturbed(): Boolean

    /** The app's own ping and banner, for somebody made up. Nothing of it is kept. */
    fun announce(banner: Boolean)

    /** Takes the test notifications away. */
    fun clear()
}

private fun check(what: What, ok: Boolean, good: String, bad: String, fix: Fix) =
    if (ok) Check(what, Verdict.PASS, good) else Check(what, Verdict.FAIL, bad, fix)

fun grants(phone: PhoneState): List<Check> {
    val access = phone.access
    return listOfNotNull(
        when {
            !access.notificationAccess -> Check(What.ACCESS, Verdict.FAIL, "Not given, so the guard can't see anything", Fix.ACCESS)
            access.listenerConnected -> Check(What.ACCESS, Verdict.PASS, "Given, and the guard is listening")
            access.connecting -> Check(What.ACCESS, Verdict.UNKNOWN, "Still connecting. Try again in a moment")
            else -> Check(What.ACCESS, Verdict.FAIL, "Given, but the guard stopped. $TURN_AGAIN", Fix.ACCESS)
        },
        check(What.OVERLAY, access.overlay, "Allowed", "Not allowed, so no banner can show", Fix.OVERLAY),
        check(What.NOTIFICATIONS, access.notifications, "Allowed", "Off, so it can't tell you if it stops", Fix.NOTIFICATIONS),
        check(What.BATTERY, access.unrestrictedBattery, "Unrestricted", "Restricted, so the phone may stop the guard", Fix.BATTERY),
        check(What.CONTACTS, access.contacts, "Allowed", "Not allowed, so numbers can't be matched", Fix.CONTACTS)
            .takeIf { phone.contactsNeeded },
        when (phone.ringer) {
            AudioManager.RINGER_MODE_NORMAL -> Check(What.RINGER, Verdict.PASS, "Sound is on")
            AudioManager.RINGER_MODE_VIBRATE -> Check(What.RINGER, Verdict.PASS, "On vibrate, so pings only buzz")
            else -> Check(What.RINGER, Verdict.FAIL, "On silent, so no ping is heard", Fix.SOUND)
        },
        check(What.DND, phone.disturbOff, "Off", "On, so no ping is played", Fix.DND),
        when {
            phone.importance == NotificationManager.IMPORTANCE_NONE -> Check(What.CHANNEL, Verdict.FAIL, "Blocked", Fix.CHANNEL)
            phone.importance < NotificationManager.IMPORTANCE_DEFAULT || !phone.channelSounds ->
                Check(What.CHANNEL, Verdict.FAIL, "Silenced, so muting can't be proved", Fix.CHANNEL)
            else -> Check(What.CHANNEL, Verdict.PASS, "Not blocked or silenced")
        },
    )
}

/** Tries things for real and says only what it saw. */
class SelfTest(
    private val bench: ProofBench,
    private val clock: () -> Long = System::currentTimeMillis,
    private val elapsed: () -> Long = android.os.SystemClock::elapsedRealtime,
) {
    /** [ms] from posting to the guard getting it, null if it never did. [rang] as far as the phone says. */
    private class Shot(val ms: Long?, val rang: Boolean)

    suspend fun run(show: (Report) -> Unit) {
        var report = Report(busy = true)
        show(report)
        val phone = bench.state()
        bench.clear()
        report = report.copy(checks = grants(phone))
        show(report)
        report = muting(report, phone)
        if (report.ask == null) report = ping(report, show) else report = report.copy(busy = false)
        show(report)
    }

    suspend fun answer(report: Report, yes: Boolean, show: (Report) -> Unit) {
        val asked = report.ask ?: return
        var next = report.copy(ask = null, busy = true)
        show(next)
        next = when (asked) {
            Question.CONTROL -> if (yes) second(next) else next.with(
                Check(What.MUTE, Verdict.UNKNOWN, "No sound even with the mute off. Turn notification volume up", Fix.SOUND),
            )
            Question.MUTED -> next.with(if (yes) RANG else SILENT)
            Question.PING -> next.with(pinged(yes, bench.state()))
        }
        next = when {
            asked == Question.PING || next.ask != null -> next.copy(busy = false)
            else -> ping(next, show)
        }
        show(next)
    }

    private suspend fun shot(): Shot? {
        val sent = clock()
        val from = elapsed()
        val heard = bench.post() ?: return null
        val key = withTimeoutOrNull(HEAR_MILLIS) { heard.await() } ?: return Shot(null, false)
        val ms = elapsed() - from
        // The phone may note the sound a moment after it hands the notification over.
        delay(SETTLE_MILLIS)
        return Shot(ms, bench.alertedAt(key) >= sent)
    }

    private fun trip(shot: Shot?) = when {
        shot == null -> Check(What.TRIP, Verdict.UNKNOWN, "The test couldn't be posted", Fix.NOTIFICATIONS)
        shot.ms == null -> Check(What.TRIP, Verdict.FAIL, "A test never reached it. $TURN_AGAIN", Fix.ACCESS)
        else -> Check(What.TRIP, Verdict.PASS, "A test reached it in ${shot.ms} ms")
    }

    private suspend fun muting(report: Report, phone: PhoneState): Report {
        fun untold(why: String, fix: Fix? = null) = report.with(Check(What.MUTE, Verdict.UNKNOWN, why, fix))
        if (!phone.access.listenerConnected) {
            return report.with(Check(What.TRIP, Verdict.UNKNOWN, "The guard isn't listening", Fix.ACCESS))
                .with(Check(What.MUTE, Verdict.UNKNOWN, "The guard isn't listening", Fix.ACCESS))
        }
        if (!phone.guardOn) return report.with(trip(shot())).with(Check(What.MUTE, Verdict.UNKNOWN, "The guard is off, so nothing is muted"))

        // The control: a test that should be heard, or hearing nothing later would prove nothing.
        val control = try {
            if (!bench.lift()) return untold("The guard isn't listening", Fix.ACCESS)
            shot()
        } finally {
            bench.restore()
        }
        val heard = report.with(trip(control))
        fun unsure(why: String, fix: Fix? = null) = heard.with(Check(What.MUTE, Verdict.UNKNOWN, why, fix))
        return when {
            control?.ms == null -> unsure("The test didn't arrive")
            bench.disturbed() -> unsure("Something else arrived just then. Try again")
            control.rang -> second(heard)
            else -> unsure("The phone didn't say whether the test made a sound").copy(ask = Question.CONTROL)
        }
    }

    /** The same test with the mute on. */
    private suspend fun second(report: Report): Report {
        fun unsure(why: String) = report.with(Check(What.MUTE, Verdict.UNKNOWN, why))
        if (!bench.state().guardOn) return unsure("The guard is off, so nothing is muted")
        // If the control needed his ears, so does this.
        val byEar = report.checks.any { it.what == What.MUTE }
        val muted = shot()
        return when {
            muted?.ms == null -> unsure("The second test didn't arrive")
            muted.rang -> report.with(RANG)
            byEar -> unsure("Waiting for your answer").copy(ask = Question.MUTED)
            else -> report.with(SILENT)
        }
    }

    private suspend fun ping(report: Report, show: (Report) -> Unit): Report {
        show(report.copy(busy = true))
        // Apart from the tests, so that one sound isn't taken for another.
        delay(APART_MILLIS)
        val phone = bench.state()
        bench.announce(phone.bannersOn)
        return report.with(Check(What.PING, Verdict.UNKNOWN, "Waiting for your answer")).copy(ask = Question.PING, busy = false)
    }

    private fun pinged(yes: Boolean, phone: PhoneState): Check {
        if (yes) return Check(What.PING, Verdict.PASS, "You got it")
        val fix = when {
            phone.bannersOn && !phone.access.overlay -> Fix.OVERLAY
            !phone.disturbOff -> Fix.DND
            else -> Fix.SOUND
        }
        return Check(What.PING, Verdict.FAIL, "It didn't reach you. Check the volume and what is marked above", fix)
    }

    companion object {
        const val HEAR_MILLIS = 2_500L
        const val SETTLE_MILLIS = 300L
        const val APART_MILLIS = 1_500L
        private val RANG = Check(What.MUTE, Verdict.FAIL, "A test made a sound with the mute on. $TURN_AGAIN", Fix.ACCESS)
        private val SILENT = Check(What.MUTE, Verdict.PASS, "A test rang with the mute off and stayed silent with it on")
    }
}
