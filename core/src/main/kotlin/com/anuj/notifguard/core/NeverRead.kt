package com.anuj.notifguard.core

/** Who Raku never reads: bank and payment apps, and texts from a business. Decided before any text is touched. */
object NeverRead {
    val moneyApps = setOf(
        "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus", "com.snapwork.hdfc", "com.csam.icici.bank.imobile",
        "com.axis.mobile", "com.msf.kbank.mobile", "com.bankofbaroda.mconnect", "net.one97.paytm", "com.phonepe.app",
        "com.google.android.apps.nbu.paisa.user", "in.org.npci.upiapp", "com.dreamplug.androidapp",
    )

    /** A business's sender name such as "VM-HDFCBK". The last letter says what kind of text it is. */
    internal val header = Regex("[A-Z]{2}-[A-Z0-9]{3,11}(-[A-Z])?")
    private val shortCode = Regex("\\d{3,8}")

    /** Whether an SMS app's [title] is a business's sender. "-P" is an advert, which is no secret. */
    private fun business(title: String): Boolean {
        if (shortCode.matches(title)) return true
        val suffix = (header.matchEntire(title) ?: return false).groupValues[1]
        return suffix in setOf("", "-T", "-S", "-G")
    }

    /**
     * Whether nothing of a notification from [packageName] may be read. [title] is looked at for SMS apps only.
     * Somebody he picked or made private under that very app and sender is read as ever.
     */
    fun holds(packageName: String, title: String?, contacts: List<Contact>): Boolean {
        fun linked(matches: (Handle) -> Boolean) = contacts.any { c -> c.handles.any { it.packageName == packageName && matches(it) } }
        if (packageName in moneyApps) return !linked { true }
        if (packageName !in AppNames.sms || !business(TextCleaner.display(title))) return false
        val key = TextCleaner.key(title)
        return !linked { TextCleaner.key(it.value.removePrefix("@")) == key }
    }
}

/** Codes and bank texts that came some other way. They are looked at in memory and never kept. */
object NeverKeep {
    internal val amount = Regex("(?:₹|\\brs\\.?|\\binr)\\s?\\d|\\bdebited (?:by|for|with) \\d", RegexOption.IGNORE_CASE)
    private val bankWords = Regex(
        "\\b(?:debited|credited|withdrawn|spent|a/c|acct|(?:avl|avbl|available)\\.? ?bal|balance|card ending|card xx\\d*|" +
            "upi ?ref|ref ?no|txn)\\b|\\bupi:",
        RegexOption.IGNORE_CASE,
    )

    /** What is written in a notification's place in the log. */
    const val LEFT_OUT = "[Left out: a code or bank text]"

    /** A code anywhere; bank wording anywhere but a chat that isn't SMS. */
    fun holds(text: String, packageName: String): Boolean =
        OneTimeCode.isIn(text) ||
            (packageName !in AppNames.chat || packageName in AppNames.sms) &&
            amount.containsMatchIn(text) && bankWords.containsMatchIn(text)

    /** Whether any of its words holds one, alone or read together as one notification. */
    fun isIn(raw: RawNotification): Boolean {
        val shown = listOfNotNull(raw.title, raw.bigTitle, raw.text, raw.bigText, raw.subText, raw.summaryText)
        val rest = raw.textLines + raw.messages.mapNotNull { it.text } + raw.extras.values +
            listOfNotNull(raw.conversationTitle, raw.selfName) + raw.people.mapNotNull { it.name }
        return (shown + rest + shown.joinToString("\n")).any { holds(it, raw.packageName) }
    }

    /** Without a single word of it, whoever wrote them. */
    fun strip(raw: RawNotification): RawNotification = raw.copy(
        title = null, bigTitle = null, text = LEFT_OUT, bigText = null, subText = null, summaryText = null,
        textLines = emptyList(), conversationTitle = null, messages = emptyList(), people = emptyList(),
        selfName = null, extras = emptyMap(),
    )
}
