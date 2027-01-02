package com.anuj.notifguard.core

/** Whether a text hands him a one-time code: a word for one, and four to eight digits that aren't something else. */
object OneTimeCode {
    private val sure = Regex(
        "(?<![\\p{L}\\p{N}])(?:otp|o\\.t\\.p|one[- ]?time (?:password|passcode|pin|code)|verification|passcode|ओटीपी)(?![\\p{L}\\p{M}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )
    /** Words that mean it only close to the number, and not in an advert. */
    private val maybe = Regex("(?<![\\p{L}\\p{N}])(?:code|pin)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    private val otherCodes = Regex(
        "(?<![\\p{L}])(?:pin[- ]?code|(?:postal|zip|area|country|std|promo|coupon|referral|discount|offer|qr|error)[- ]?code)(?![\\p{L}])",
        RegexOption.IGNORE_CASE,
    )
    private val advert = Regex("(?<![\\p{L}])(?:off|discount|cashback|coupon|promo|sale)(?![\\p{L}])|%", RegexOption.IGNORE_CASE)
    private val number = Regex("(?<![\\p{L}\\p{N}])(?:\\d{3}-\\d{3}|\\d{4,8})(?![\\p{L}\\p{N}])")

    /** Money, an order, an account or a phone number leads up to it. */
    private val before = Regex(
        "(?:[₹$€£+#]|(?<![\\p{L}])(?:rs\\.?|inr|usd|order|id|no\\.|ref|txn|a/c|account|ending|ending in|call|helpline)|\\d[.,/:-]|\\d{3} )\\s*[:.]?\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val after = Regex("^(?:[.,/:-]\\d|/-| \\d{3}|\\s?%|\\s?(?:rs|rupees|inr)(?![\\p{L}]))", RegexOption.IGNORE_CASE)

    private const val NEAR = 30
    /** A title, a text and a few lines of an inbox. */
    private const val READ = 2 * TextCleaner.TEXT
    /** How far round a number [before] and [after] can see. */
    private const val LEAD = 64
    private const val TRAIL = 12

    fun isIn(text: String): Boolean {
        val plain = otherCodes.replace(text.take(READ), " ")
        val numbers = number.findAll(plain).filter {
            // Only what is right beside it: the whole text for each number would take for ever.
            !before.containsMatchIn(plain.substring((it.range.first - LEAD).coerceAtLeast(0), it.range.first)) &&
                !after.containsMatchIn(plain.substring(it.range.last + 1, (it.range.last + 1 + TRAIL).coerceAtMost(plain.length)))
        }.toList()
        if (numbers.isEmpty()) return false
        if (sure.containsMatchIn(plain)) return true
        if (advert.containsMatchIn(plain)) return false
        return maybe.findAll(plain).any { word ->
            numbers.any { it.range.first - word.range.last in 0..NEAR || word.range.first - it.range.last in 0..NEAR }
        }
    }
}
