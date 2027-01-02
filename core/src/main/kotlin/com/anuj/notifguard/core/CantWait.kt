package com.anuj.notifguard.core

/** What can't wait, though nobody he picked sent it: somebody at the door, and money leaving. Both off until asked for. */
class CantWait(private val deduper: MessageDeduper = MessageDeduper()) {

    /** Stays in the shade; [ping] when it says something not said before. */
    class Through(val reason: String, val ping: Boolean)

    /** In the order they happen. */
    enum class Door { OUT, NEAR, ARRIVED }

    fun judge(parsed: ParsedNotification, settings: GuardSettings): Through? {
        val raw = parsed.raw
        if (raw.isGroupSummary || raw.hidden) return null
        // Delivery trackers are often posted as low importance, which is no reason to miss the door.
        if (settings.atDoor && raw.importance >= 2) {
            door(raw)?.let {
                // One ping for each step of one order, however often its progress is redrawn.
                return Through("through-door", deduper.isNew("door|${raw.key}|$it", raw.postTime, SAME_ORDER))
            }
        }
        if (settings.moneyOut && raw.importance >= 3 && !raw.isOngoing) {
            moneyOut(parsed)?.let {
                return Through("through-money", deduper.isNew("money|${raw.packageName}|$it", raw.postTime, SAME_DEBIT))
            }
        }
        return null
    }

    companion object {
        private const val SAME_ORDER = 30 * 60_000L
        private const val SAME_DEBIT = 10 * 60_000L

        val doorApps = setOf(
            "in.swiggy.android", "com.application.zomato", "com.grofers.customerapp", "com.zeptoconsumerapp",
            "in.amazon.mShop.android.shopping", "com.amazon.mShop.android.shopping", "com.flipkart.android",
            "com.bigbasket.mobileapp", "com.ubercab", "com.ubercab.eats", "com.olacabs.customer", "com.rapido.passenger",
        )

        val moneyApps = setOf(
            "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus", "com.snapwork.hdfc", "com.csam.icici.bank.imobile",
            "com.axis.mobile", "com.msf.kbank.mobile", "com.bankofbaroda.mconnect", "net.one97.paytm", "com.phonepe.app",
            "com.google.android.apps.nbu.paisa.user", "in.org.npci.upiapp", "com.dreamplug.androidapp",
        )

        private fun words(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

        private val advert = words(
            "\\d\\s?% |\\d\\s?%\$|\\boff\\b(?! the)|\\boffers?\\b|\\bsale\\b|coupon|cashback|\\bdeals?\\b|\\bwin\\b|" +
                "order now|book now|apply now|pre-?approved|\\bloan\\b|hungry|craving|in your (?:city|area)|\\brewards?\\b",
        )

        private const val WHO = "(?:partner|rider|driver|captain|valet|agent|executive|order|delivery|package|parcel|cab|ride|auto|bike)"
        private val arrived = words(
            "\\b(?:has|have) (?:arrived|reached)\\b|\\b$WHO\\b[^.!?\\n]{0,30}\\b(?:is here|is outside|arrived|reached your)|" +
                "\\bat your (?:door|doorstep|gate|pickup|location)\\b|waiting (?:for you )?(?:outside|at (?:the|your))",
        )
        private val near = words(
            "\\b$WHO\\b[^.!?\\n]{0,40}\\b(?:nearby|near (?:you|your)|is near|almost there|reaching|around the corner)|" +
                "\\b(?:almost there|arriving now|is nearby)\\b|\\b(?:arriving|reaching|arrives) in (?:1|2|one|two) ?min",
        )
        private val out = words("\\bout for delivery\\b")
        /** Not yet, over already, or him getting somewhere. */
        private val notNow = words(
            "will be out for delivery|\\bdelivered\\b|destination|you(?:'ve| have|’ve)? (?:arrived|reached)|has reached our|" +
                "reached (?:the|our) (?:restaurant|store|hub|facility|warehouse)|at the (?:restaurant|store)",
        )

        fun door(raw: RawNotification): Door? {
            if (raw.packageName !in doorApps || raw.category == "promo" || raw.category == "recommendation") return null
            val said = listOfNotNull(raw.title, raw.text, raw.bigText, raw.subText).joinToString("\n")
            if (advert.containsMatchIn(said) || notNow.containsMatchIn(said)) return null
            return when {
                arrived.containsMatchIn(said) -> Door.ARRIVED
                near.containsMatchIn(said) -> Door.NEAR
                out.containsMatchIn(said) -> Door.OUT
                else -> null
            }
        }

        private val amount = words("(?:₹|\\brs\\.?|\\binr)\\s?\\d|\\bdebited (?:by|for|with) \\d")
        private val left = words("\\bdebited\\b|\\bdebit of\\b|\\bspent\\b|\\bwithdrawn\\b|\\bdeducted\\b|\\bpaid\\b|\\bsent\\b|\\bpurchase of\\b")
        /** Money coming in, not gone yet, not gone after all, or somebody selling something. */
        private val stayed = words(
            "sent you|paid you|\\breceived\\b|credited (?:to|in|into) (?:your|a/c|ac|acct)|(?:a/c|account|acct)\\b[^.;\\n]{0,30}\\b(?:is |has been )?credited|" +
                "will be|to be debited|\\bdue\\b|request|\\bfailed\\b|declined|unsuccessful|reversed|refund|\\botp\\b|" +
                "offer|cashback|\\bwin\\b|pre-?approved|\\bloan\\b|apply now|% off|get up ?to",
        )

        /** What it says when [parsed] is a bank or a payment app telling him money has gone. */
        fun moneyOut(parsed: ParsedNotification): String? {
            val raw = parsed.raw
            val said = when (raw.packageName) {
                in AppNames.sms -> {
                    // Banks write from a name such as VM-HDFCBK. A number that says this is somebody else.
                    if (TextCleaner.phone(parsed.conversationName ?: raw.title) != null) return null
                    parsed.latestText.ifEmpty { raw.bigText ?: raw.text.orEmpty() }
                }
                in moneyApps -> listOfNotNull(raw.title, raw.bigText ?: raw.text).joinToString("\n")
                else -> return null
            }
            if (!amount.containsMatchIn(said) || !left.containsMatchIn(said) || stayed.containsMatchIn(said)) return null
            return said.takeUnless { OneTimeCode.isIn(it) }
        }
    }
}
