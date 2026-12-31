package com.anuj.notifguard.core

/** Realistic notifications as the listener would copy them. */
object Samples {
    const val WA = AppNames.WHATSAPP
    const val IG = AppNames.INSTAGRAM
    const val DIALER = AppNames.SAMSUNG_DIALER

    const val RAHUL_JID = "919876543210@s.whatsapp.net"
    const val GANG_JID = "120363021234567890@g.us"

    fun msg(sender: String?, text: String, time: Long = 1000) =
        RawMessage(text, time, sender?.let { RawPerson(it) })

    fun waDm(
        name: String = "Rahul",
        text: String = "hey",
        time: Long = 1000,
        jid: String? = RAHUL_JID,
        title: String = name,
    ) = RawNotification(
        key = "0|$WA|1|$jid|10100",
        packageName = WA,
        tag = jid,
        postTime = time,
        category = "msg",
        groupKey = "0|$WA|g:wa",
        importance = 4,
        template = "android.app.Notification\$MessagingStyle",
        title = title,
        text = text,
        messages = listOf(msg(name, text, time)),
        selfName = "You",
        shortcutId = jid,
    )

    fun waGroup(
        group: String = "College Gang",
        sender: String = "Rahul",
        text: String = "class cancelled",
        time: Long = 2000,
        title: String = "$group: $sender",
    ) = RawNotification(
        key = "0|$WA|1|$GANG_JID|10100",
        packageName = WA,
        tag = GANG_JID,
        postTime = time,
        category = "msg",
        groupKey = "0|$WA|g:wa",
        importance = 4,
        title = title,
        text = text,
        conversationTitle = group,
        isGroupConversation = true,
        messages = listOf(msg(sender, text, time)),
        selfName = "You",
        shortcutId = GANG_JID,
    )

    fun waPlain(title: String, text: String, jid: String? = null) =
        RawNotification(
            key = "0|$WA|2|$title|10100", packageName = WA, category = "msg",
            title = title, text = text, shortcutId = jid, postTime = 3000,
        )

    fun waSummary(vararg lines: String, text: String = "${lines.size} messages from 2 chats") = RawNotification(
        key = "0|$WA|0|summary|10100",
        packageName = WA,
        category = "msg",
        groupKey = "0|$WA|g:wa",
        isGroupSummary = true,
        template = "android.app.Notification\$InboxStyle",
        title = "WhatsApp",
        text = text,
        textLines = lines.toList(),
        postTime = 4000,
    )

    fun waCall(caller: String = "Mom", missed: Boolean = false) = RawNotification(
        key = "0|$WA|3|call|10100",
        packageName = WA,
        category = if (missed) "missed_call" else "call",
        isOngoing = !missed,
        isClearable = missed,
        importance = 4,
        title = caller,
        text = if (missed) "Missed voice call" else "Incoming voice call",
        postTime = 5000,
    )

    fun igDm(title: String = "rahul_x", text: String = "yo", self: String? = null) = RawNotification(
        key = "0|$IG|64278|$title|10200",
        packageName = IG,
        category = "msg",
        channelId = "ig_direct",
        title = title,
        text = text,
        selfName = self,
        postTime = 6000,
    )

    fun igGroup(sender: String = "rahul_x", text: String = "where are you") =
        igDm(title = "Goa Trip 🌴", text = "$sender: $text")

    fun igLike(user: String = "priya_x") = RawNotification(
        key = "0|$IG|9|like|10200",
        packageName = IG,
        category = "social",
        channelId = "ig_likes",
        title = "Instagram",
        text = "$user liked your photo.",
        postTime = 7000,
    )

    fun missedCall(caller: String = "Mom, Mobile", title: String = "Missed call") = RawNotification(
        key = "0|$DIALER|1|missed|10300",
        packageName = DIALER,
        category = "missed_call",
        importance = 3,
        title = title,
        text = caller,
        postTime = 8000,
    )

    fun ringing(caller: String = "+91 98765 43210") = RawNotification(
        key = "0|${AppNames.SAMSUNG_INCALL}|2|ring|10300",
        packageName = AppNames.SAMSUNG_INCALL,
        category = "call",
        isOngoing = true,
        isClearable = false,
        importance = 4,
        title = caller,
        text = "Incoming call",
        postTime = 8500,
    )

    fun app(pkg: String = "com.bank.app", title: String = "Offer", text: String = "50% off", category: String? = null) =
        RawNotification(
            key = "0|$pkg|5|null|10400", packageName = pkg, category = category,
            title = title, text = text, postTime = 9000,
        )

    fun name(value: String, pkg: String? = null) = Handle(pkg, HandleType.NAME, value)

    val rahul = Contact(id = 1, name = "Rahul", handles = listOf(name("Rahul", WA), Handle(IG, HandleType.USERNAME, "rahul_x")))
    val mom = Contact(id = 2, name = "Mom", handles = listOf(name("Mom")))
    val gang = Contact(id = 3, name = "College Gang", kind = ContactKind.GROUP, handles = listOf(name("College Gang", WA)))
    val her = Contact(
        id = 4, name = "Priya", tier = Tier.PRIVATE,
        handles = listOf(
            name("Priya ❤️", WA),
            Handle(IG, HandleType.USERNAME, "priya_x"),
            Handle(null, HandleType.PHONE, "+91 90000 11111"),
        ),
    )
    val everyone = listOf(rahul, mom, gang, her)
}
