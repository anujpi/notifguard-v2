package com.anuj.notifguard.core

import kotlinx.serialization.Serializable

/** One notification and what should be done with it: a file in core's test samples, or an entry of a test export. */
@Serializable
data class Sample(
    val expectKind: String,
    val expectName: String? = null,
    /** What the phone recorded: its reason, then what was done and how long each step took. */
    val decision: String? = null,
    val steps: List<String> = emptyList(),
    val raw: RawNotification,
    val cases: List<Case> = emptyList(),
)

/** The same notification as seen with one set of people and settings. */
@Serializable
data class Case(
    val who: String? = null,
    val contacts: List<Contact> = emptyList(),
    val settings: GuardSettings = GuardSettings(),
    /** It was already in the shade when the listener connected. */
    val replay: Boolean = false,
    /** What the phone's contacts hold behind each contact link. */
    val phones: Map<String, List<String>> = emptyMap(),
    /** The rest of the shade, which only a summary line is judged by. */
    val active: List<RawNotification> = emptyList(),
    val expect: Expect,
)

@Serializable
data class Expect(
    val reason: String,
    val shade: String,
    val alert: String,
    /** "none", or how it is shown: "person", "group" or "private". */
    val presentation: String,
    val store: String,
    val contact: String?,
) {
    companion object {
        fun of(decision: Decision) = Expect(
            reason = decision.reason,
            shade = decision.shade.name,
            alert = decision.alert.name,
            presentation = when {
                !decision.showBanner || decision.contact == null && decision.hit == null -> "none"
                decision.contact?.tier == Tier.PRIVATE -> "private"
                decision.parsed.kind == ConversationKind.GROUP -> "group"
                else -> "person"
            },
            store = decision.storeIn.name,
            contact = decision.contact?.name,
        )
    }
}
