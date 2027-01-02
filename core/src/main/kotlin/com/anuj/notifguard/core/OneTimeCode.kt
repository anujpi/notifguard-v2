package com.anuj.notifguard.core

/** Whether a text hands him a one-time code: a word for one, and four to eight digits or so that aren't something else. */
object OneTimeCode {
    private val sure = Regex(
        "(?<![\\p{L}\\p{N}])(?:[mt]?otps?|o[. ]t[. ]p|2fa|two[- ]factor|one[- ]?time (?:password|passcode|pin|code)|verification|passcode|" +
            "(?:security|login|log-in|sign-in|access) code|ओटीपी|सत्यापन)(?![\\p{L}\\p{M}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )
    /** Words that mean it only close to the number, and not in an advert. */
    private val maybe = Regex(
        "(?<![\\p{L}\\p{N}])(?:code|pin|कोड|verify|log ?in|sign ?in|(?:do not|don'?t|don’t|never) share)(?![\\p{L}\\p{M}\\p{N}])",
        RegexOption.IGNORE_CASE,
    )
    private val otherCodes = Regex(
        "(?<![\\p{L}])(?:pin[- ]?code|(?:postal|zip|area|country|std|promo|coupon|referral|discount|offer|qr|error|dress|source|class|course|subject)[- ]?code|पिन ?कोड)(?![\\p{L}\\p{M}])",
        RegexOption.IGNORE_CASE,
    )
    private val advert = Regex("(?<![\\p{L}])(?:off|discount|cashback|coupon|promo|sale)(?![\\p{L}])|%", RegexOption.IGNORE_CASE)
    private val number = Regex("(?<![\\p{L}\\p{N}])(?:\\d{3}-\\d{3}|\\d{4,8})(?![\\p{L}\\p{N}])")
    /** Written apart, or with letters in it: only a code if the word is close by. */
    private val parted = Regex(
        "(?<![\\p{L}\\p{N}])(?:\\d{3}[ .]\\d{3}|\\d{4}[ .-]\\d{4}|\\d{2}([ .-])\\d{2}\\1\\d{2}|\\d(?:[ .-]\\d){3,7}|" +
            "(?=[A-Z0-9-]{0,8}\\d)(?=[A-Z0-9-]{0,8}[A-Z])(?![A-Z]{2,}-?\\d+(?![A-Z0-9-]))[A-Z0-9]{2,4}-?[A-Z0-9]{2,4})(?![\\p{L}\\p{N}])",
    )

    /** Money, an order, an account or a phone number leads up to it. */
    private val before = Regex(
        "(?:[₹$€£+#]|(?<![\\p{L}])(?:rs\\.?|inr|usd|order|id|no\\.|ref|txn|a/c|account|ending|ending in|call|helpline)|\\d[.,/:-]|\\d{3} )\\s*[:.]?\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val after = Regex("^(?:[.,/:-]\\d|/-| \\d{3}|\\s?%|\\s?(?:rs|rupees|inr)(?![\\p{L}]))", RegexOption.IGNORE_CASE)
    private val dashes = Regex("[\\u2010-\\u2015\\u2212]")

    private const val NEAR = 30
    /** A title, a text and a few lines of an inbox. */
    private const val READ = 2 * TextCleaner.TEXT
    /** How far round a number [before] and [after] can see. */
    private const val LEAD = 64
    private const val TRAIL = 12
    /** No message has more numbers, or more words for a code, worth a look. */
    private const val LOOKS = 100

    /** Full-width and Hindi digits, and odd spaces and dashes, as plain ones. */
    private fun plain(text: String): String {
        val cut = text.take(READ)
        if (cut.all { it.code < 128 }) return cut
        val even = TextCleaner.even(cut).replace(dashes, "-")
        return String(CharArray(even.length) { i -> even[i].let { if (it.code > 127 && it.isDigit()) '0' + Character.digit(it, 10) else it } })
    }

    fun isIn(text: String): Boolean {
        if (text.length < 4) return false
        val plain = otherCodes.replace(plain(text), " ")
        // The words first: they are quickly found missing, and most messages have none.
        val certain = sure.findAll(plain).take(LOOKS).map { it.range }.toList()
        val close = maybe.findAll(plain).take(LOOKS).map { it.range }.toList()
        if (certain.isEmpty() && close.isEmpty()) return false
        fun near(at: IntRange, words: List<IntRange>) = words.any { at.first - it.last in 0..NEAR || it.first - at.last in 0..NEAR }
        fun stands(at: IntRange) =
            // Only what is right beside it: the whole text for each number would take for ever.
            !before.containsMatchIn(plain.substring((at.first - LEAD).coerceAtLeast(0), at.first)) &&
                !after.containsMatchIn(plain.substring(at.last + 1, (at.last + 1 + TRAIL).coerceAtMost(plain.length)))
        val numbers = number.findAll(plain).take(LOOKS).map { it.range }.filter(::stands).toList()
        if (numbers.isNotEmpty() && certain.isNotEmpty()) return true
        val split = parted.findAll(plain).take(LOOKS).map { it.range }.filter(::stands).toList()
        if (split.any { near(it, certain) }) return true
        if (advert.containsMatchIn(plain)) return false
        return (numbers + split).any { near(it, close) }
    }
}
