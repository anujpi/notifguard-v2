package com.anuj.notifguard.core

enum class Shade { KEEP, CANCEL }
enum class AlertKind { NONE, DEFAULT, PICKED, PRIVATE }
enum class StoreIn { NONE, INBOX, QUIET, VAULT }

/** What the service must do with one notification. The service adds no policy of its own. */
data class Decision(
    val shade: Shade,
    val alert: AlertKind,
    val showBanner: Boolean,
    val storeIn: StoreIn,
    val contact: Contact?,
    val parsed: ParsedNotification,
    /** Messages not seen before; only these are stored and announced. */
    val newMessages: List<ParsedMessage>,
    /** Short machine-readable reason, shown in the debug screen, e.g. "private-direct". */
    val reason: String,
    /** The newest message with one of his words, when that is why it is heard: the banner says this one. */
    val hit: ParsedMessage? = null,
    /** More to do for the same notification: what others wrote in it, when a private person's messages are in it too. */
    val asides: List<Decision> = emptyList(),
    /**
     * Only the name says it is a private person, in an app that isn't known to be about people. It is hidden all the same,
     * but its words are not shown and nothing leads back into that notification.
     */
    val posed: Boolean = false,
    /** Their name, but not the chat he linked. They are shown and heard, but nothing is answered there and no ring breaks through silent. */
    val stranger: Boolean = false,
) {
    /** The first of [asides]. */
    val aside: Decision? get() = asides.firstOrNull()
}

interface NotificationParser {
    fun parse(raw: RawNotification): ParsedNotification
}

/**
 * [inGroup] = the contact spoke inside a group that is not itself the match. [nameOnly] = nothing but a name or number not
 * tied to any app, shown by an app that isn't known to be about people; only ever for a private person. [stranger] = the
 * name fits, but the chat's id is another than the one linked: they may have a new account, or somebody else has their name.
 */
data class Match(val contact: Contact, val via: HandleType, val inGroup: Boolean, val nameOnly: Boolean = false, val stranger: Boolean = false)

interface IdentityMatcher {
    fun match(parsed: ParsedNotification, contacts: List<Contact>): Match?

    /** Handles that would match this notification's sender (and group), strongest first. Used for tap-to-link. */
    fun handlesFor(parsed: ParsedNotification): List<Handle>
}

interface GuardEngine {
    /**
     * @param active other notifications currently in the shade (used for bundle summaries).
     * @param replay true when sweeping what was already there on listener connect: hide and store, never alert.
     */
    fun decide(
        raw: RawNotification,
        contacts: List<Contact>,
        settings: GuardSettings,
        active: List<RawNotification> = emptyList(),
        replay: Boolean = false,
    ): Decision

    /** Keys of bundle summaries that name the private person and are now safe to cancel. Call after removals. */
    fun leakingSummaries(active: List<RawNotification>, contacts: List<Contact>): List<String>

    /** Copy safe to write to the debug log: private text and names masked, shape kept. */
    fun redactForLog(raw: RawNotification, contacts: List<Contact>): RawNotification
}
