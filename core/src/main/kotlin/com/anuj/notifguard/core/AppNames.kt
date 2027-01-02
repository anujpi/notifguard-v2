package com.anuj.notifguard.core

object AppNames {
    const val WHATSAPP = "com.whatsapp"
    const val WHATSAPP_BUSINESS = "com.whatsapp.w4b"
    const val INSTAGRAM = "com.instagram.android"
    const val SAMSUNG_DIALER = "com.samsung.android.dialer"
    const val SAMSUNG_INCALL = "com.samsung.android.incallui"
    const val GOOGLE_DIALER = "com.google.android.dialer"
    const val TELECOM = "com.android.server.telecom"
    const val TRUECALLER = "com.truecaller"
    const val SAMSUNG_MESSAGES = "com.samsung.android.messaging"
    const val GOOGLE_MESSAGES = "com.google.android.apps.messaging"
    const val TELEGRAM = "org.telegram.messenger"
    const val SNAPCHAT = "com.snapchat.android"
    const val MESSENGER = "com.facebook.orca"
    const val DISCORD = "com.discord"
    const val GMAIL = "com.google.android.gm"
    const val SIGNAL = "org.thoughtcrime.securesms"

    private val labels = mapOf(
        WHATSAPP to "WhatsApp",
        WHATSAPP_BUSINESS to "WhatsApp Business",
        INSTAGRAM to "Instagram",
        SAMSUNG_DIALER to "Phone",
        SAMSUNG_INCALL to "Phone",
        GOOGLE_DIALER to "Phone",
        TELECOM to "Phone",
        TRUECALLER to "Truecaller",
        SAMSUNG_MESSAGES to "Messages",
        GOOGLE_MESSAGES to "Messages",
        TELEGRAM to "Telegram",
        SNAPCHAT to "Snapchat",
        MESSENGER to "Messenger",
        DISCORD to "Discord",
        GMAIL to "Gmail",
        SIGNAL to "Signal",
    )

    val whatsApp = setOf(WHATSAPP, WHATSAPP_BUSINESS)
    val phone = setOf(SAMSUNG_DIALER, SAMSUNG_INCALL, GOOGLE_DIALER, TELECOM, TRUECALLER)

    /** SMS and email hold codes, bills and college mail: they stay in the shade unless he moves them himself. */
    val sms = setOf(SAMSUNG_MESSAGES, GOOGLE_MESSAGES, "com.android.mms", "com.android.messaging")
    /** [sms], and those that show texts besides calls. */
    val texts = sms + TRUECALLER
    val mail = setOf(
        GMAIL, "com.samsung.android.email.provider", "com.microsoft.office.outlook", "com.yahoo.mobile.client.android.mail",
        "ch.protonmail.android", "com.zoho.mail", "com.fsck.k9", "net.thunderbird.android", "me.bluemail.mail",
    )

    /** Apps whose plain title/text notifications can be read as a conversation. */
    val chat = whatsApp + setOf(
        INSTAGRAM, SAMSUNG_MESSAGES, GOOGLE_MESSAGES, TELEGRAM, SNAPCHAT, MESSENGER, DISCORD, SIGNAL,
    )

    /** Apps where a notification can be about a person without being a message from them. */
    val social = chat + phone + GMAIL

    /**
     * Whether a name shown here is taken to be the person's: an app known to be about people, or one a chat of somebody in
     * [contacts] was linked from. Any app can put any name on a notification, and one that is [doubted] only goes by a known name.
     */
    fun namesPeople(packageName: String, contacts: List<Contact>, doubted: Boolean = false): Boolean =
        !doubted && (packageName in social || packageName in sms || packageName in mail) ||
            contacts.any { contact -> contact.handles.any { h -> h.packageName?.let { if (doubted) it == packageName else samePackage(it, packageName) } == true } }

    fun label(packageName: String): String =
        labels[packageName] ?: packageName.substringAfterLast('.').replaceFirstChar(Char::uppercase)

    /** The dialer, in-call screen and telecom service are one "Phone" app for matching. */
    fun samePackage(a: String, b: String): Boolean = a == b || (a in phone && b in phone)

    /** Whether a contact's handle counts here. For the private person WhatsApp Business is WhatsApp too. */
    fun handleApplies(handle: Handle, packageName: String, tier: Tier, doubted: Boolean = false): Boolean {
        val own = handle.packageName ?: return true
        // For somebody private it stays at what hides most.
        if (doubted && tier == Tier.PICKED) return own == packageName
        return samePackage(own, packageName) || (tier == Tier.PRIVATE && own in whatsApp && packageName in whatsApp)
    }
}
