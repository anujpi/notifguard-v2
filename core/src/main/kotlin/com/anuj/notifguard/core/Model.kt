package com.anuj.notifguard.core

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** Everything read from one status bar notification. No Android types, so samples replay in JVM tests. */
@Serializable
data class RawNotification(
    val key: String,
    val packageName: String,
    val id: Int = 0,
    val tag: String? = null,
    val postTime: Long = 0,
    val category: String? = null,
    val channelId: String? = null,
    val groupKey: String? = null,
    val isGroupSummary: Boolean = false,
    /** FLAG_ONGOING_EVENT or FLAG_FOREGROUND_SERVICE. */
    val isOngoing: Boolean = false,
    val isClearable: Boolean = true,
    val onlyAlertOnce: Boolean = false,
    /** NotificationManager.IMPORTANCE_*; 4 or more means the system shows its own popup. */
    val importance: Int = 3,
    val template: String? = null,
    val title: String? = null,
    val bigTitle: String? = null,
    val text: String? = null,
    val bigText: String? = null,
    val subText: String? = null,
    val summaryText: String? = null,
    val textLines: List<String> = emptyList(),
    val conversationTitle: String? = null,
    val isGroupConversation: Boolean = false,
    val messages: List<RawMessage> = emptyList(),
    val people: List<RawPerson> = emptyList(),
    val selfName: String? = null,
    val shortcutId: String? = null,
    /** Remaining extras as text, for debugging. The engine reads only [instagramSender] from them. */
    val extras: Map<String, String> = emptyMap(),
    /** Android 15 held the words back, as it does with one-time codes: this is a copy without them. */
    val hidden: Boolean = false,
    /** Never read: only where it is and what kind, with none of its words. Never saved. */
    @Transient val unread: Boolean = false,
    /** It goes by the name of an app Raku knows, but didn't come with the phone or from a store. Never saved. */
    @Transient val doubted: Boolean = false,
    /** It held more words than are read, so some are missing here. Never saved. */
    @Transient val cut: Boolean = false,
)

/**
 * Instagram's own number for the account that caused this, the same as the key of its sender. It stays when the
 * shown name is a username one time and a full name the next, and on activity that carries no sender at all.
 */
val RawNotification.instagramSender: String?
    get() {
        if (packageName != AppNames.INSTAGRAM) return null
        val sender = extras["$INSTAGRAM_LOG.sender_id"]
        return sender?.takeIf { it.length > 3 && it.all(Char::isDigit) && it != extras["$INSTAGRAM_LOG.intended_recipient_id"] }
    }

private const val INSTAGRAM_LOG = "com.instagram.android.igns.logging"

@Serializable
data class RawPerson(
    val name: String? = null,
    val key: String? = null,
    val uri: String? = null,
    /** Numbers the phone's own contacts hold for [uri]. Apps don't send these; see [withPhones]. */
    val phones: List<String> = emptyList(),
)

/** Fills in the numbers behind every contact link, as [find] knows them. */
fun RawNotification.withPhones(find: (uri: String) -> List<String>): RawNotification {
    fun RawPerson.known(): RawPerson {
        val numbers = uri?.takeIf { it.startsWith("content:") }?.let(find).orEmpty()
        return if (numbers.isEmpty()) this else copy(phones = numbers)
    }
    return copy(people = people.map { it.known() }, messages = messages.map { it.copy(sender = it.sender?.known()) })
}

/** Linked by a number, which most chat apps only give as a link into the phone's contacts. */
val Contact.linkedByNumber: Boolean get() = enabled && handles.any { it.type == HandleType.PHONE }

/** [sender] is null when the message was written by the phone's owner. */
@Serializable
data class RawMessage(val text: String? = null, val time: Long = 0, val sender: RawPerson? = null)

enum class ConversationKind { DIRECT, GROUP, BUNDLE_SUMMARY, INCOMING_CALL, MISSED_CALL, OTHER }

data class ParsedMessage(val text: String, val time: Long, val sender: RawPerson?)

data class ParsedNotification(
    val raw: RawNotification,
    val kind: ConversationKind,
    /** Cleaned group name for GROUP, person name/number for DIRECT and calls; null when unknown. */
    val conversationName: String?,
    /** Who wrote the latest message (or who called). */
    val sender: RawPerson?,
    /** Oldest first, without the owner's own messages. */
    val messages: List<ParsedMessage>,
) {
    val latestText: String get() = messages.lastOrNull()?.text.orEmpty()
}

@Serializable enum class ContactKind { PERSON, GROUP }
@Serializable enum class Tier { PICKED, PRIVATE }
@Serializable enum class HandleType { SHORTCUT_ID, PERSON_KEY, CONTACT_URI, PHONE, USERNAME, NAME }

/** One way a contact shows up in one app. [packageName] null = any app. */
@Serializable
data class Handle(val packageName: String?, val type: HandleType, val value: String)

@Serializable enum class Aura { EMBER, ROSE, GOLD, JADE, OCEAN, ORCHID, ICE, LIME }
/** PHONE is one of the phone's own sounds, FILE a copy of a file he chose; [Contact.soundRef] says which. */
@Serializable enum class PingSound { DEFAULT, SOFT, BELL, DROP, KNOCK, CHIME, MARIMBA, RISE, FALL, PLUCK, BLIP, PHONE, FILE, NONE }
@Serializable enum class PingVibration { TICK, DOUBLE, HEARTBEAT, LONG, NONE }
@Serializable enum class PrivateStyle { AFTERGLOW, HEARTBEAT, STARDUST, MARBLE, CAT, SLOTH }

/** How a picked person's or group's banner arrives. */
@Serializable enum class BannerStyle { MARBLE, CAT, SLOTH }

@Serializable
data class Contact(
    /** 0 = not saved yet. */
    val id: Long = 0,
    val name: String,
    val kind: ContactKind = ContactKind.PERSON,
    val tier: Tier = Tier.PICKED,
    val handles: List<Handle> = emptyList(),
    val enabled: Boolean = true,
    /** PICKED: also ping when they write in a group. PRIVATE: also hide groups where they spoke last. */
    val includeGroups: Boolean = false,
    val aura: Aura = Aura.EMBER,
    /** Emoji shown in the orb; for the private person, the shape Stardust gathers into. */
    val symbol: String? = null,
    val sound: PingSound = PingSound.DEFAULT,
    val vibration: PingVibration = PingVibration.DOUBLE,
    val privateStyle: PrivateStyle = PrivateStyle.AFTERGLOW,
    val bannerStyle: BannerStyle = BannerStyle.MARBLE,
    /** Switched off only until then. */
    val backAt: Long? = null,
    /** Off every night from this hour to [nightTo]. Only for PICKED: hiding somebody has no hours. */
    val nightFrom: Int? = null,
    val nightTo: Int = 7,
    /** Plugged in by hand during a night, whose rest then doesn't count. */
    val upUntil: Long? = null,
    /** Minutes after which an unread message of theirs pings once more. Only for PICKED. */
    val againAfter: Int? = null,
    /** Two calls close together ring even on silent. Only for a PICKED person: hiding somebody makes no sound. */
    val ringTwice: Boolean = false,
    /** PHONE: the sound's address. FILE: the name of the app's copy. */
    val soundRef: String? = null,
    val soundTitle: String? = null,
    /** He chose a sound for this private person. Without it they make none, whatever [sound] says. */
    val privateSound: Boolean = false,
    /** The modes they still get through in. Only for PICKED. */
    val modes: Set<ModeId> = emptySet(),
    /** Off only because a mode is on. Never saved. */
    @Transient val resting: Boolean = false,
) {
    val heardSound: PingSound get() = if (tier == Tier.PRIVATE && !privateSound) PingSound.NONE else sound

    /** The same with [sound] picked for them, which is what lets a private person be heard. */
    fun chose(sound: PingSound, ref: String? = null, title: String? = null): Contact =
        copy(sound = sound, soundRef = ref, soundTitle = title, privateSound = tier == Tier.PRIVATE && sound != PingSound.NONE)

    fun switched(on: Boolean, backAt: Long? = null): Contact = copy(enabled = on, backAt = backAt.takeIf { !on })

    /** The same by his own hand at [now], which counts for the whole night it falls in, or that [backAt] falls in. */
    fun turned(on: Boolean, now: Long, backAt: Long? = null, zone: ZoneId = ZoneId.systemDefault()): Contact =
        switched(on, backAt).copy(upUntil = (if (on) now else backAt)?.let { nightEnds(it, zone) })

    /** When the night [now] falls in is over, or null by day. */
    fun nightEnds(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val from = nightFrom?.takeIf { it != nightTo && tier == Tier.PICKED } ?: return null
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        // The night that began yesterday, or the one that begins today.
        return listOf(today.minusDays(1), today).firstNotNullOfOrNull { day ->
            val start = day.atTime(from, 0).atZone(zone).toInstant().toEpochMilli()
            val end = (if (nightTo > from) day else day.plusDays(1)).atTime(nightTo, 0).atZone(zone).toInstant().toEpochMilli()
            end.takeIf { now in start until end }
        }
    }

    /** What holds at [now], clock and night included. Only to look at: what is saved is the contact itself. */
    fun standing(now: Long, zone: ZoneId = ZoneId.systemDefault()): Contact {
        val here = at(now)
        val end = here.nightEnds(now, zone)?.takeIf { here.enabled && (upUntil == null || now >= upUntil) } ?: return here
        return here.switched(false, end)
    }

    /** As it stands at [now]: back on once its time has come. */
    fun at(now: Long): Contact = if (!enabled && backAt != null && now >= backAt) switched(true) else this
}

@Serializable enum class OthersMode { SILENCE, TUCK_AWAY }

/** Where what one app shows goes, from whoever wasn't picked. */
enum class AppWay { SOUND, SHADE, QUIET }

@Serializable enum class PrivateReveal { ANIMATION_ONLY, TAP_TO_PEEK, SHOW_MESSAGE }

@Serializable
data class GuardSettings(
    val guardOn: Boolean = true,
    val othersMode: OthersMode = OthersMode.SILENCE,
    val allowedPackages: Set<String> = emptySet(),
    /** Apps he gave a place of their own. The rest follow [othersMode], but for SMS and email: see [way]. */
    val appModes: Map<String, OthersMode> = emptyMap(),
    val allowReminders: Boolean = true,
    val bannersOn: Boolean = true,
    /** Skip our banner when the app's own popup is already showing. */
    val skipBannerWhenAppPopsUp: Boolean = false,
    val privateReveal: PrivateReveal = PrivateReveal.TAP_TO_PEEK,
    /** Leave a first letter and a count in the shade for unread private messages. */
    val privateInShade: Boolean = true,
    /** Say on the lock screen that a private message came, not from whom. */
    val privateOnLock: Boolean = true,
    val debugLogging: Boolean = false,
    val setupDone: Boolean = false,
    /** He has pulled a plug by hand on Home, and in Settings, so nothing there needs to tell him that he can. */
    val pulledOne: Boolean = false,
    val pulledRest: Boolean = false,
    /** He says Raku is on Samsung's list of apps never put to sleep. Android can't be asked. */
    val neverSleeps: Boolean = false,
    /** The guard is off only until then. */
    val guardBackAt: Long? = null,
    /** A message with one of these gets through, whoever wrote it. */
    val words: List<String> = emptyList(),
    /** His own short answers, a tap away over every reply field. */
    val answers: List<String> = listOf("On my way", "In class, will call later", "Ok"),
    /** Getting through for whoever wasn't picked: several tries close together, and one-time codes. */
    val urgentThrough: Boolean = false,
    val codesThrough: Boolean = false,
    /** Chats he said are not a picked person's, as "contact id:chat id". No names: these settings are kept in the clear. */
    val notThem: Set<String> = emptySet(),
    /** Exam dates and deadlines are taken out of messages and reminded of. */
    val dueDates: Boolean = true,
    /** Can't wait: a delivery or cab arriving, and money leaving an account. */
    val atDoor: Boolean = false,
    val moneyOut: Boolean = false,
    /** What he changed about Lecture, Exam and Sleep. */
    val modes: Map<ModeId, ModeRules> = emptyMap(),
    val modeRun: ModeRun? = null,
    /** When he last ended one by hand. */
    val modeEndedAt: Long? = null,
    val lastMode: ModeId = ModeId.LECTURE,
    /** The last one he ended by hand, as it ran: [modeRun] and [modeEndedAt] no longer say when it began. */
    val endedRun: ModeRun? = null,
    /** When the mode ended that he has caught up on, or waved away. */
    val caughtUp: Long? = null,
) {
    fun guard(on: Boolean, backAt: Long? = null): GuardSettings = copy(guardOn = on, guardBackAt = backAt.takeIf { !on })

    /** As they stand at [now]: see [Contact.at]. */
    fun at(now: Long): GuardSettings = if (!guardOn && guardBackAt != null && now >= guardBackAt) guard(true) else this

    fun way(packageName: String): AppWay = when {
        packageName in allowedPackages -> AppWay.SOUND
        mode(packageName) == OthersMode.TUCK_AWAY -> AppWay.QUIET
        else -> AppWay.SHADE
    }

    private fun mode(packageName: String): OthersMode = appModes[packageName] ?: when (packageName) {
        in AppNames.sms, in AppNames.mail -> OthersMode.SILENCE
        else -> othersMode
    }

    /** He gave it a place of its own. */
    fun moved(packageName: String): Boolean = packageName in allowedPackages || packageName in appModes

    /** Back to where it goes by itself. */
    fun without(packageName: String): GuardSettings =
        copy(allowedPackages = allowedPackages - packageName, appModes = appModes - packageName)

    /** Put where it would go anyway, it isn't pinned there: it follows along when the rest are moved. */
    fun with(packageName: String, way: AppWay): GuardSettings {
        val free = without(packageName)
        return when (way) {
            free.way(packageName) -> free
            AppWay.SOUND -> free.copy(allowedPackages = free.allowedPackages + packageName)
            AppWay.QUIET -> free.copy(appModes = free.appModes + (packageName to OthersMode.TUCK_AWAY))
            AppWay.SHADE -> free.copy(appModes = free.appModes + (packageName to OthersMode.SILENCE))
        }
    }
}
