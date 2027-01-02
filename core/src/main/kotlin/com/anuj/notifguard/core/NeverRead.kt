package com.anuj.notifguard.core

/** Who Raku never reads: bank and payment apps, texts from a business, and mail from a bank. Decided before any text is touched. */
object NeverRead {
    val moneyApps = setOf(
        "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus", "com.snapwork.hdfc", "com.csam.icici.bank.imobile",
        "com.axis.mobile", "com.msf.kbank.mobile", "com.bankofbaroda.mconnect", "net.one97.paytm", "com.phonepe.app",
        "com.google.android.apps.nbu.paisa.user", "in.org.npci.upiapp", "com.dreamplug.androidapp",
    )

    /** A business's sender name such as "VM-HDFCBK". The last letter says what kind of text it is. */
    internal val header = Regex("[A-Z]{2}-[A-Z0-9]{3,11}(-[A-Z])?")
    private val shortCode = Regex("(?:\\+?91[ -]?)?\\d{3,8}|(?:\\+?91[ -]?)?1600[ -]?\\d{3}[ -]?\\d{3,4}")

    private const val BANKS = "hdfc|icici|sbi|axis|kotak|idfc|idbi|pnb|rbl|hsbc|indusind|canara|citi|bob|boi|csb|dcb|federal|union|yes|au|uco"
    /** The name or address of a bank or payment service. Kotak is a surname too, so alone it has to be the whole name. */
    private val bankName = Regex(
        "(?<![a-z0-9])(?:(?<!question |blood |food |power |data |seed |eye |west |river |left |right )bank|banking|netbanking|" +
            "(?:$BANKS) ?(?:bank|bk|bnk|cards?|alerts?|upi)[a-z]*|hdfc|icici|sbi|idfc|idbi|pnb|rbl|hsbc|indusind|canara|citi|" +
            "kotak(?= (?:mahindra|securities|811))|standard chartered|stanchart|deutsche|paytm|phonepe|google ?pay|gpay|bhim|upi|npci|razorpay|" +
            "paypal|american express|amex|rupay|mastercard|credit cards?|debit cards?)(?![a-z0-9])|^kotak$|" +
            "^[a-z]{2}-?(?:$BANKS)(?:bank|bk|bnk|inb|upi)[a-z]*(?:-[a-z])?$|" +
            "(?:bank|banking|card|cards|upi|paytm|phonepe)[a-z]*\\.[a-z.]{2,}$|(?<![a-z])(?:$BANKS|citi|hsbc|sc)\\.(?:com|co\\.in|in|bank\\.in|net)$",
        RegexOption.IGNORE_CASE,
    )
    private val cred = Regex("CRED(?: .*)?|.*@cred\\.club", RegexOption.DOT_MATCHES_ALL)
    private val dashes = Regex("[\\u2010-\\u2015\\u2212\\uFF0D]")
    private val count = Regex("\\s*\\(\\d{1,4}\\)$")

    /** Whether [sender], as an app shows it, is a bank or payment service. */
    fun banks(sender: String?): Boolean {
        val shown = shown(sender).replace('_', ' ')
        // Of an address only the part after the @ says who it is.
        val at = shown.substringAfterLast('@', "").trim(' ', '>', ')')
        return if (at.isEmpty() || ' ' in at) bankName.containsMatchIn(shown) || cred.matches(shown)
        else bankName.containsMatchIn(at) || at == "cred.club" || bankName.containsMatchIn(shown.substringBefore('<', "").trim())
    }

    /** With plain dashes, and without the "(2)" some apps put behind a name. */
    private fun shown(title: String?) = TextCleaner.display(title).take(TextCleaner.NAME).replace(dashes, "-").replace(count, "")

    /** Whether an SMS app's [title] is a business's sender. "-P" is an advert, which is no secret. */
    private fun business(title: String?): Boolean {
        val shown = shown(title)
        if (shortCode.matches(shown)) return true
        val suffix = (header.matchEntire(shown) ?: return banks(shown)).groupValues[1]
        return suffix != "-P"
    }

    /** Whether [name] is who a bank or business writes as in [packageName]. [sms]: it is the phone's SMS app, known to Raku or not. */
    fun secretSender(packageName: String, name: String?, sms: Boolean = false): Boolean = when {
        packageName in moneyApps -> true
        sms || packageName in AppNames.texts -> business(name)
        packageName in AppNames.mail -> banks(name)
        else -> false
    }

    /**
     * Whether nothing of a notification from [packageName] may be read. [title] is looked at for SMS and mail apps only.
     * Somebody he picked or made private is read as ever: under that very app and sender, or by the name he gave them.
     */
    fun holds(packageName: String, title: String?, contacts: List<Contact>, sms: Boolean = false): Boolean {
        fun linked(matches: (Handle) -> Boolean) = contacts.any { c -> c.handles.any { it.packageName == packageName && matches(it) } }
        if (packageName in moneyApps) return !linked { true }
        if (!secretSender(packageName, title, sms)) return false
        val key = TextCleaner.key(title)
        // Mail may have the address behind the name.
        val name = TextCleaner.key(title?.substringBefore('<'))
        val phone = TextCleaner.phone(title)
        fun says(value: String) = TextCleaner.key(value.removePrefix("@")).let { it.isNotEmpty() && (it == key || it == name) } ||
            phone != null && TextCleaner.phone(value) == phone
        return contacts.none { c -> says(c.name) } && !linked { says(it.value) } &&
            contacts.none { c -> c.handles.any { it.packageName == null && says(it.value) } }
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
    /** How only a bank writes an account: "XX1234". */
    private val masked = Regex("(?:(?<!x)x{2,}|(?<!\\*)\\*{2,}|\\bending (?:in |with )?)\\s?\\d{3,4}\\b", RegexOption.IGNORE_CASE)
    /** What a bank may write on top of that in a chat. */
    private val bankTalk = Regex("\\b(?:password|passcode|pin|mpin|cvv|kyc|login|log ?in|account|statement|card|loan|emi|due|payment|transaction)\\b", RegexOption.IGNORE_CASE)

    /** What is written in a notification's place in the log. */
    const val LEFT_OUT = "[Left out: a code or bank text]"

    /**
     * A code anywhere; whatever a bank or business sends; bank wording anywhere but a chat, and in a chat when [sender]
     * is called like a bank or it is written as only a bank writes.
     */
    fun holds(text: String, packageName: String, sender: String? = null): Boolean {
        if (sender != null && NeverRead.secretSender(packageName, sender)) return true
        if (OneTimeCode.isIn(text)) return true
        val chat = packageName in AppNames.chat && packageName !in AppNames.texts
        val money = amount.containsMatchIn(text)
        if (money && (!chat || masked.containsMatchIn(text)) && bankWords.containsMatchIn(text)) return true
        return chat && sender != null && NeverRead.banks(sender) &&
            (money || bankWords.containsMatchIn(text) || bankTalk.containsMatchIn(text))
    }

    /** Messages of which [holds] is true, also where a code follows in a message of its own. */
    fun among(messages: List<ParsedMessage>, packageName: String): Set<ParsedMessage> {
        val held = messages.filterTo(HashSet()) { holds(it.text, packageName, it.sender?.name) }
        messages.zipWithNext { a, b -> if (split(a.text, b.text, a.sender == b.sender)) { held += a; held += b } }
        return held
    }

    private fun split(a: String, b: String, same: Boolean) = same && a.length <= SHORT && b.length <= SHORT && OneTimeCode.isIn("$a\n$b")

    /** As much of a line as may be the sender's name. */
    private const val SENDER = 40
    private const val SHORT = 200

    private class Asked(val raw: RawNotification, val held: Boolean)

    /** Asked several times about each notification, and not cheap. */
    @Volatile private var last: Asked? = null

    /** Whether any of its words holds one, alone or read together as one notification. */
    fun isIn(raw: RawNotification): Boolean {
        last?.takeIf { it.raw === raw }?.let { return it.held }
        return look(raw).also { last = Asked(raw, it) }
    }

    private fun look(raw: RawNotification): Boolean {
        val shown = listOfNotNull(raw.title, raw.bigTitle, raw.text, raw.bigText, raw.subText, raw.summaryText)
        val rest = raw.textLines + raw.messages.mapNotNull { it.text } + raw.extras.values +
            listOfNotNull(raw.conversationTitle, raw.selfName) + raw.people.mapNotNull { it.name }
        // Several mails in one: each line starts with who sent it.
        if (raw.packageName in AppNames.mail && (raw.textLines + raw.title + raw.messages.map { it.sender?.name }).any { NeverRead.banks(it?.take(SENDER)) }) return true
        if (raw.messages.isEmpty() && shown.drop(1).any { holds(it, raw.packageName, raw.title) }) return true
        if (raw.messages.any { m -> m.sender != null && m.text != null && holds(m.text, raw.packageName, m.sender.name) }) return true
        if (raw.messages.zipWithNext().any { (a, b) -> split(a.text.orEmpty(), b.text.orEmpty(), a.sender == b.sender) }) return true
        return (shown + rest + shown.distinct().joinToString("\n")).distinct().any { holds(it, raw.packageName) }
    }

    /** Without a single word of it, whoever wrote them. Apps put words into tags and keys too. */
    fun strip(raw: RawNotification): RawNotification = raw.copy(
        key = "${raw.packageName}|${raw.id}", tag = null, channelId = null, groupKey = null, shortcutId = null,
        title = null, bigTitle = null, text = LEFT_OUT, bigText = null, subText = null, summaryText = null,
        textLines = emptyList(), conversationTitle = null, messages = emptyList(), people = emptyList(),
        selfName = null, extras = emptyMap(),
    )
}
