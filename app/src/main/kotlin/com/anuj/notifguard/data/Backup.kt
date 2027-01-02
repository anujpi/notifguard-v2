package com.anuj.notifguard.data

import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.NeverRead
import com.anuj.notifguard.core.TextCleaner
import com.anuj.notifguard.core.PingSound
import com.anuj.notifguard.core.Tier
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What goes into the file: who he picked and how he set the app up. Never messages or the vault. */
@Serializable
data class Backup(val contacts: List<Contact>, val settings: GuardSettings)

/** The file can't be used. [message] is said to him as it is. */
class BadBackup(message: String) : Exception(message)

/**
 * Magic, version, iterations, salt and IV in the clear, then the rest sealed with AES-256-GCM under a key made
 * from his password. The clear part is authenticated with it, so none of it can be changed unnoticed.
 */
object BackupFormat {
    const val MIN_PASSWORD = 8
    const val MAX_BYTES = 5 * 1024 * 1024
    const val ITERATIONS = 600_000
    /** What earlier files were written with, and the least that is still read. */
    const val MIN_ITERATIONS = 210_000
    /** A file may ask for more work than ours does, but not so much that opening it hangs the phone. */
    const val MAX_ITERATIONS = 2_000_000
    const val VERSION = 1

    private val magic = "NGBK".toByteArray()
    private const val SALT = 16
    private const val IV = 12
    private const val TAG_BITS = 128
    private val header = magic.size + 1 + Int.SIZE_BYTES + SALT + IV

    const val NOT_OURS = "That isn't a Raku file."
    const val NEWER = "That file is from a newer Raku. Update the app first."
    const val WRONG = "Wrong password, or the file is damaged."
    const val DAMAGED = "That file is damaged."
    /** More than anyone could have picked. A file with more was not made here. */
    const val MAX_CONTACTS = 1000
    const val MAX_HANDLES = 2000
    const val TOO_BIG = "That file is too big to be one of ours."

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    private val common = setOf(
        "password", "password1", "password12", "password123", "passw0rd", "12345678", "123456789", "1234567890",
        "qwertyui", "qwertyuiop", "qwerty12", "qwerty123", "1q2w3e4r", "1qaz2wsx", "abcdefgh", "abcd1234", "abc12345",
        "iloveyou", "sunshine", "princess", "football", "baseball", "trustno1", "welcome1", "letmein1", "admin123",
    )

    /** One of the first anybody would try. */
    fun obvious(password: String): Boolean =
        password.toSet().size <= 1 || password.length < 12 && password.all(Char::isDigit) || password.lowercase() in common

    /** Slow on purpose: not for the main thread. */
    fun seal(backup: Backup, password: CharArray, iterations: Int = ITERATIONS): ByteArray {
        require(password.size >= MIN_PASSWORD)
        val salt = ByteArray(SALT).also(SecureRandom()::nextBytes)
        val iv = ByteArray(IV).also(SecureRandom()::nextBytes)
        val head = ByteBuffer.allocate(header).put(magic).put(VERSION.toByte()).putInt(iterations).put(salt).put(iv).array()
        val plain = json.encodeToString(Backup.serializer(), backup).toByteArray()
        val sealed = cipher(Cipher.ENCRYPT_MODE, password, salt, iterations, iv, head).doFinal(plain)
        plain.fill(0)
        return head + sealed
    }

    /** All of it, checked, or [BadBackup]. Slow on purpose: not for the main thread. */
    fun open(bytes: ByteArray, password: CharArray): Backup {
        if (bytes.size > MAX_BYTES) throw BadBackup(TOO_BIG)
        if (bytes.size < magic.size || !bytes.copyOf(magic.size).contentEquals(magic)) throw BadBackup(NOT_OURS)
        if (bytes.size > magic.size && bytes[magic.size] > VERSION) throw BadBackup(NEWER)
        if (bytes.size < header + TAG_BITS / 8) throw BadBackup(DAMAGED)
        val head = ByteBuffer.wrap(bytes, magic.size, header - magic.size)
        if (head.get().toInt() != VERSION) throw BadBackup(DAMAGED)
        val iterations = head.int
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) throw BadBackup(DAMAGED)
        val salt = ByteArray(SALT).also { head.get(it) }
        val iv = ByteArray(IV).also { head.get(it) }
        val plain = try {
            cipher(Cipher.DECRYPT_MODE, password, salt, iterations, iv, bytes.copyOf(header))
                .doFinal(bytes, header, bytes.size - header)
        } catch (e: GeneralSecurityException) {
            throw BadBackup(WRONG)
        }
        val backup = runCatching { json.decodeFromString(Backup.serializer(), plain.decodeToString()) }.getOrNull()
        plain.fill(0)
        return backup?.takeIf { it.contacts.size <= MAX_CONTACTS && it.contacts.all(::sound) }?.modest() ?: throw BadBackup(DAMAGED)
    }

    /** An hour outside the day would stop the app wherever the night is worked out. */
    private fun sound(contact: Contact) =
        contact.handles.size <= MAX_HANDLES && contact.name.isNotBlank() && (contact.nightFrom ?: 0) in 0..23 && contact.nightTo in 0..23

    /** With no more of anything than somebody could have set up by hand: some of it is gone over for every message. */
    private fun Backup.modest() = Backup(
        contacts.map {
            it.copy(
                name = TextCleaner.clip(it.name, TextCleaner.NAME), symbol = it.symbol?.take(MAX_SYMBOL), againAfter = it.againAfter?.takeIf { m -> m in 1..DAY },
                handles = it.handles.filter { h -> h.value.isNotBlank() && h.value.length <= TextCleaner.NAME },
            )
        },
        settings.copy(
            words = settings.words.filter { it.isNotBlank() && it.length <= MAX_WORD }.take(MAX_WORDS),
            answers = settings.answers.map { TextCleaner.clip(it, TextCleaner.NAME) }.take(MAX_WORDS),
            allowedPackages = settings.allowedPackages.take(MAX_APPS).toSet(),
            appModes = settings.appModes.entries.take(MAX_APPS).associate { it.key to it.value },
            notThem = settings.notThem.take(MAX_APPS).toSet(),
            modes = settings.modes.mapValues { (_, rules) ->
                rules.copy(
                    slots = rules.slots.filter { s -> s.from in 0..DAY && s.to in 0..DAY && s.days.all { it in 1..7 } }.take(MAX_SLOTS),
                    minutes = rules.minutes.coerceIn(1, DAY), until = rules.until?.takeIf { it in 0 until DAY },
                )
            },
        ),
    )

    private const val DAY = 24 * 60
    private const val MAX_SYMBOL = 64
    private const val MAX_WORD = 100
    private const val MAX_WORDS = 200
    private const val MAX_SLOTS = 100
    private const val MAX_APPS = 2000

    private fun cipher(mode: Int, password: CharArray, salt: ByteArray, iterations: Int, iv: ByteArray, head: ByteArray): Cipher {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        val key = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
            updateAAD(head)
            key.fill(0)
        }
    }
}

/** The whole stream, giving up as soon as it is longer than any file of ours. */
fun InputStream.readBackup(): ByteArray {
    val all = ByteArrayOutputStream()
    val part = ByteArray(16 * 1024)
    while (true) {
        val n = read(part)
        if (n < 0) return all.toByteArray()
        all.write(part, 0, n)
        if (all.size() > BackupFormat.MAX_BYTES) throw BadBackup(BackupFormat.TOO_BIG)
    }
}

suspend fun GuardRepository.backup(): Backup {
    awaitReady()
    return Backup(contacts.value.sortedBy { it.id }.map { it.copy(id = 0).forAnotherPhone() }, settings.value)
}

/**
 * Adds what the file holds to what is here. Somebody already here under the same name and chats is replaced. Nobody
 * who is private, here or in the file, may come out of it in the open: whoever shares a link or a name with them is
 * the same somebody. Somebody already here keeps their own sound. A bank or business sender isn't brought back, as its
 * codes would be kept from then on: he can pick it again himself. Returns how many were left out for that.
 */
suspend fun GuardRepository.bringBack(file: Backup, now: Long = System.currentTimeMillis()): Int {
    var left = 0
    // Leaving the page must not leave half of them behind.
    withContext(NonCancellable) {
        awaitReady()
        val banks = file.contacts.map { it to it.withoutBanks(contacts.value) }
        left = banks.count { it.second == null }
        val backup = file.copy(
            contacts = banks.mapNotNull { it.second },
            settings = file.settings.copy(allowedPackages = file.settings.allowedPackages.filterTo(HashSet()) { it !in NeverRead.moneyApps || it in settings.value.allowedPackages }),
        )
        val here = contacts.value.toMutableList()
        // The file may rename a private person halfway through, so they are known by what they were called here too.
        val were = here.filter { it.tier == Tier.PRIVATE }.toMutableList()
        // A file may name any sound at all, and none of this phone's.
        val all = backup.contacts.map { it.forAnotherPhone() }
        all.forEach { filed ->
            // Exact first, so that a picked namesake of a private person stays his own.
            var old = here.firstOrNull { it.same(filed) }
            val private = {
                val hidden = here.filter { it.tier == Tier.PRIVATE } + were
                val found = hidden.firstOrNull { it.sharesLink(filed) } ?: hidden.firstOrNull { mine ->
                    // Not by name where the file holds the private one as well, as somebody else.
                    mine.namesake(filed) && all.none { it !== filed && it.tier == Tier.PRIVATE && it.namesake(filed) && it.sharesLink(mine) }
                }
                here.firstOrNull { it.id == found?.id }
            }
            var copies = emptyList<Contact>()
            var namesakes = emptyList<Contact>()
            if (filed.tier == Tier.PRIVATE) {
                val others = here.filter { it.tier != Tier.PRIVATE && it !== old }
                copies = others.filter { it.sharesLink(filed) }
                // A name alone may be somebody else's. Kept apart, but hidden, unless the file itself has them picked.
                namesakes = others.filter { mine ->
                    mine !in copies && mine.namesake(filed) && all.none { it.tier != Tier.PRIVATE && it.same(mine) }
                }
                old = old ?: private() ?: copies.firstOrNull()
                copies = copies.filter { it.id != old?.id }
            } else {
                old = old ?: private()
            }
            var next = filed.at(now).copy(
                id = old?.id ?: 0,
                upUntil = filed.upUntil?.takeIf { it > now },
                handles = (filed.handles + old?.handles.orEmpty() + copies.flatMap { it.handles }).distinct(),
            )
            // Switched off they aren't hidden, so a file that has them picked doesn't get to say whether they are on.
            if (old?.tier == Tier.PRIVATE && next.tier != Tier.PRIVATE) {
                next = next.copy(tier = Tier.PRIVATE, includeGroups = old.includeGroups, enabled = old.enabled, backAt = old.backAt, privateSound = false)
            }
            old?.let {
                next = next.copy(
                    sound = it.sound, soundRef = it.soundRef, soundTitle = it.soundTitle,
                    privateSound = it.tier == Tier.PRIVATE && it.privateSound,
                )
            }
            namesakes.forEach { tuck(it.id) }
            val id = saveContact(next)
            check(id != 0L) { "Nothing can be saved now" }
            copies.forEach { fold(it.id, id) }
            namesakes.forEach { check(saveContact(it.copy(tier = Tier.PRIVATE, privateSound = false)) != 0L) { "Nothing can be saved now" } }
            here.replaceAll { if (it in namesakes) it.copy(tier = Tier.PRIVATE, privateSound = false) else it }
            val gone = copies.map { it.id } + listOfNotNull(old?.id)
            here.removeAll { it.id in gone }
            here.add(next.copy(id = id))
        }
        // How this phone stands is its own: setup, hints already seen, and whether the guard is on.
        updateSettings { phone ->
            backup.settings.copy(
                setupDone = phone.setupDone,
                pulledOne = phone.pulledOne,
                pulledRest = phone.pulledRest,
                neverSleeps = phone.neverSleeps,
                guardOn = phone.guardOn,
                guardBackAt = phone.guardBackAt,
                debugLogging = phone.debugLogging,
                privateReveal = phone.privateReveal,
                modeRun = phone.modeRun,
                modeEndedAt = phone.modeEndedAt,
                endedRun = phone.endedRun,
                caughtUp = phone.caughtUp,
            )
        }
        clearDamaged()
    }
    return left
}

/** Without what would have a bank's messages kept, or null if that was all of it. What is linked [here] already stays. */
private fun Contact.withoutBanks(here: List<Contact>): Contact? {
    // Of somebody private only what is surely a bank: nobody hidden may be left out for a nickname like "143".
    fun bank(name: String) = NeverRead.banks(name) || tier != Tier.PRIVATE && name.length > 3 && NeverRead.secretSender(AppNames.GOOGLE_MESSAGES, name)
    val rest = handles.filterNot { h ->
        here.none { h in it.handles } && (h.packageName.orEmpty() in NeverRead.moneyApps || h.type in setOf(HandleType.NAME, HandleType.PHONE) && bank(h.value))
    }
    // By name alone they would count too.
    val named = bank(name) && here.none { it.name == name }
    return copy(handles = rest).takeIf { !named && (rest.isNotEmpty() || handles.isEmpty()) }
}

/** One of the phone's sounds or a file means nothing on another phone: the phone's sound, or none for a private one. */
private fun Contact.forAnotherPhone() =
    if (sound != PingSound.PHONE && sound != PingSound.FILE) this
    else copy(sound = PingSound.DEFAULT, soundRef = null, soundTitle = null, privateSound = false)

private fun Contact.same(other: Contact) = kind == other.kind && name == other.name && handles.toSet() == other.handles.toSet()

private fun Contact.sharesLink(other: Contact) = handles.any { it in other.handles }

private fun Contact.namesake(other: Contact) = kind == other.kind && name.trim().equals(other.name.trim(), ignoreCase = true)
