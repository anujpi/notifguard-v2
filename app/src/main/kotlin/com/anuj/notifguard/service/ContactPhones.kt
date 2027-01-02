package com.anuj.notifguard.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import com.anuj.notifguard.core.TextCleaner
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Finds the phone numbers behind a contact link. WhatsApp names its chats "...@lid", which holds no number,
 * and says who wrote only as content://com.android.contacts/contacts/lookup/...
 */
class ContactPhones(
    private val context: Context,
    /** No more than one look at all the links in this long. */
    private val gapMillis: Long = 60_000,
) : (String) -> List<String> {
    private val known = ConcurrentHashMap<String, List<String>>()
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "contact-phones").apply { isDaemon = true } }
    private val refresher = Executors.newSingleThreadScheduledExecutor { Thread(it, "contact-refresh").apply { isDaemon = true } }
    private val refreshing = AtomicBoolean()
    /** When the links were last read again, in nanoseconds of running. */
    @Volatile private var refreshed: Long? = null
    private var watching = false

    fun allowed(): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    /** What is known without looking, or null. Never waits. */
    fun known(uri: String): List<String>? = if (contactUri(uri) == null || !allowed()) emptyList() else known[uri]

    /** Last ten digits of each number, or nothing when it can't be known. Waits a moment at most. */
    override fun invoke(uri: String): List<String> {
        val contact = contactUri(uri) ?: return emptyList()
        if (!allowed()) return emptyList()
        known[uri]?.let { return it }
        return runCatching {
            worker.submit<List<String>> {
                watch()
                read(contact)?.also {
                    if (known.size >= LIMIT) known.clear()
                    known[uri] = it
                }.orEmpty()
            }.get(WAIT_MS, TimeUnit.MILLISECONDS)
        }.getOrDefault(emptyList())
    }

    /** The link comes from another app, so only a plain one into the phone's own contacts is opened. */
    private fun contactUri(value: String): Uri? {
        val uri = Uri.parse(value)
        val path = uri.pathSegments
        val plain = uri.scheme == "content" && uri.authority == ContactsContract.AUTHORITY &&
            path.size >= 2 && path[0] == "contacts" &&
            if (path[1] == "lookup") path.size in 3..4 && path[2] != "encoded" else path.size == 2 && path[1].toLongOrNull() != null
        return if (plain) uri.buildUpon().clearQuery().fragment(null).build() else null
    }

    /** Null when the contacts couldn't be read, so the next message tries again. */
    private fun read(contact: Uri): List<String>? {
        val resolver = context.contentResolver
        val id = resolver.query(contact, arrayOf(ContactsContract.Contacts._ID), null, null, null)
            ?.use { if (it.moveToFirst()) it.getLong(0) else return emptyList() } ?: return null
        return resolver.query(
            Phone.CONTENT_URI, arrayOf(Phone.NORMALIZED_NUMBER, Phone.NUMBER), "${Phone.CONTACT_ID} = ?", arrayOf(id.toString()), null,
        )?.use { rows ->
            buildList {
                while (rows.moveToNext()) (TextCleaner.phone(rows.getString(0)) ?: TextCleaner.phone(rows.getString(1)))?.let(::add)
            }.distinct()
        }
    }

    /**
     * A number added or changed in Contacts counts within moments, or within [gapMillis] where the links were only just
     * read. Until it is read the old answer stands: messaging apps touch Contacts all day, and a message must not wait for that.
     */
    private fun watch() {
        if (watching) return
        context.contentResolver.registerContentObserver(
            ContactsContract.AUTHORITY_URI, true,
            object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean) {
                    // One look at the end covers a burst of changes.
                    if (!refreshing.compareAndSet(false, true)) return
                    val since = refreshed?.let { TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - it) } ?: gapMillis
                    refresher.schedule(::refresh, (gapMillis - since).coerceAtLeast(0), TimeUnit.MILLISECONDS)
                }
            },
        )
        watching = true
    }

    private fun refresh() {
        refreshing.set(false)
        refreshed = System.nanoTime()
        known.keys.toList().forEach { link ->
            val contact = contactUri(link) ?: return@forEach
            runCatching { read(contact) }.getOrNull()?.let { known[link] = it }
        }
    }

    private companion object {
        const val LIMIT = 200
        const val WAIT_MS = 1500L
    }
}
