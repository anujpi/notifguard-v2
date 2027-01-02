package com.anuj.notifguard.core

import com.anuj.notifguard.core.CantWait.Door
import com.anuj.notifguard.core.Samples.everyone
import org.junit.Assert.assertEquals
import org.junit.Test

class CantWaitTest {
    private val parser = DefaultNotificationParser()
    private val engine = DefaultGuardEngine()
    private val both = GuardSettings(atDoor = true, moneyOut = true, othersMode = OthersMode.TUCK_AWAY)

    private fun card(pkg: String, title: String, text: String, category: String? = null, time: Long = 1000) =
        Samples.app(pkg, title, text, category).copy(postTime = time)

    private fun sms(from: String, text: String, time: Long = 1000) = RawNotification(
        key = "0|${AppNames.SAMSUNG_MESSAGES}|1|$from|10500", packageName = AppNames.SAMSUNG_MESSAGES, category = "msg",
        title = from, text = text, postTime = time,
    )

    @Test fun `at the door`() {
        val swiggy = "in.swiggy.android"
        val table = listOf(
            Triple("Out for delivery", "Ramesh has picked up your order", Door.OUT),
            Triple("Your order", "Your delivery partner is nearby", Door.NEAR),
            Triple("Almost there!", "Keep your phone handy", Door.NEAR),
            Triple("Your ride", "Driver arriving in 1 min", Door.NEAR),
            Triple("Your order has arrived", "Collect it at the door", Door.ARRIVED),
            Triple("Captain has arrived", "OTP for your ride is shared in the app", Door.ARRIVED),
            Triple("Your driver is here", "KA 01 AB 1234", Door.ARRIVED),
            Triple("Out for delivery", "Your partner is waiting outside", Door.ARRIVED),
            Triple("Preparing your order", "Arriving in 25 mins", null),
            Triple("Order delivered", "Your order has been delivered", null),
            Triple("60% off", "Your favourites are out for delivery till late", null),
            Triple("Hungry?", "The best biryani has arrived in your city", null),
            Triple("New offer", "Restaurants near you", null),
            Triple("Order update", "Your order will be out for delivery soon", null),
            Triple("Trip ended", "You have arrived at your destination", null),
            Triple("Your order", "Your delivery partner has reached the restaurant", null),
        )
        table.forEach { (title, text, step) -> assertEquals("$title / $text", step, CantWait.door(card(swiggy, title, text))) }
        assertEquals(null, CantWait.door(card("com.some.game", "Your cab", "Your driver has arrived")))
        assertEquals(null, CantWait.door(card(swiggy, "Your order", "Your order has arrived", category = "promo")))
    }

    @Test fun `money out`() {
        val yes = listOf(
            "Rs.500.00 debited from A/c XX1234 on 02-01-27. Not you? Call 1800.",
            "INR 250 spent on HDFC Bank Card x1234 at AMAZON",
            "Sent Rs.40.00\nFrom HDFC Bank A/C *1234\nTo RAMESH",
            "Dear UPI user A/C X1234 debited by 20.0 on date 02Jan27 trf to RAMESH Refno 412345678901 -SBI",
            "ICICI Bank Acct XX123 debited for Rs 100.00 on 02-Jan-27; RAMESH credited. UPI:412345678901",
            "You've paid ₹120 to Chai Point",
        )
        val no = listOf(
            "Rs.500.00 credited to your A/c XX1234 on 02-01-27",
            "Your a/c XX1234 is credited with Rs 900, debited from RAMESH",
            "Ramesh sent you ₹200",
            "Rs 999 will be debited on 5 Jan towards your SIP",
            "Ramesh has requested Rs 50 from you",
            "Payment of Rs 300 failed. If debited, it is refunded",
            "123456 is your OTP for txn of Rs 500. Never share it. Rs 500 will not be debited without it",
            "Get up to ₹1000 cashback on your first UPI payment",
            "Pre-approved loan of Rs 500000. Apply now",
            "Your electricity bill of Rs 800 is due. Pay now",
            "Bhai I sent the notes",
        )
        yes.forEach { assertEquals(it, true, CantWait.moneyOut(parser.parse(sms("VM-HDFCBK", it))) != null) }
        no.forEach { assertEquals(it, null, CantWait.moneyOut(parser.parse(sms("VM-HDFCBK", it)))) }
        // A person's number is not a bank, and a chat app is not either.
        assertEquals(null, CantWait.moneyOut(parser.parse(sms("+91 91111 11111", yes[0]))))
        assertEquals(null, CantWait.moneyOut(parser.parse(Samples.waDm("Zed", yes[0]))))
        assertEquals(true, CantWait.moneyOut(parser.parse(card("com.phonepe.app", "Payment", "Paid ₹75 to Ravi"))) != null)
    }

    private fun decide(raw: RawNotification, settings: GuardSettings = both, replay: Boolean = false) =
        engine.decide(raw, everyone, settings, replay = replay)

    @Test fun `an ongoing tracker pings once for each step`() {
        fun tracker(text: String, at: Long) =
            card("in.swiggy.android", "Swiggy", text, time = at).copy(isOngoing = true, isClearable = false, importance = 2)
        assertEquals("ongoing", decide(tracker("Arriving in 20 mins", 0)).reason)
        val near = decide(tracker("Your delivery partner is nearby, 5 mins", 1000))
        assertEquals(listOf("through-door", AlertKind.DEFAULT, Shade.KEEP, false), listOf(near.reason, near.alert, near.shade, near.showBanner))
        assertEquals(AlertKind.NONE, decide(tracker("Your delivery partner is nearby, 4 mins", 60_000)).alert)
        assertEquals(AlertKind.DEFAULT, decide(tracker("Your order has arrived", 120_000)).alert)
        assertEquals(AlertKind.NONE, decide(tracker("Your order has arrived", 121_000)).alert)
    }

    @Test fun `a debit message stays in the shade and pings once`() {
        val raw = sms("VM-HDFCBK", "Rs.500 debited from A/c XX1234")
        val first = decide(raw)
        assertEquals(listOf("through-money", AlertKind.DEFAULT, Shade.KEEP, StoreIn.QUIET), listOf(first.reason, first.alert, first.shade, first.storeIn))
        assertEquals(AlertKind.NONE, decide(raw.copy(postTime = 2000)).alert)
    }

    @Test fun `off until switched on, with the guard, and on a sweep`() {
        val raw = sms("VM-HDFCBK", "Rs.500 debited from A/c XX1234")
        assertEquals("silenced", decide(raw, GuardSettings()).reason)
        assertEquals("guard-off", decide(raw.copy(postTime = 20_000_000), both.copy(guardOn = false)).reason)
        val swept = DefaultGuardEngine().decide(raw, everyone, both, replay = true)
        assertEquals(listOf(AlertKind.NONE, Shade.KEEP), listOf(swept.alert, swept.shade))
    }
}
