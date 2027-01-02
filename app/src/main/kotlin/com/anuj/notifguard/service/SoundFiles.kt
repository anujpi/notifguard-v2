package com.anuj.notifguard.service

import android.content.ContentResolver
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import com.anuj.notifguard.core.PingSound
import com.anuj.notifguard.data.GuardRepository
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A sound at an address or in a file, ready to play; null if it can't be played here. Not for the main thread. */
internal fun soundTone(context: Context, uri: Uri, attributes: AudioAttributes): Tone? {
    val player = MediaPlayer()
    val ready = runCatching {
        player.setAudioAttributes(attributes)
        player.setDataSource(context, uri)
        player.prepare()
    }.isSuccess
    if (!ready) {
        player.release()
        return null
    }
    return object : Tone {
        override fun play() = player.start()
        override fun stop() = player.release()
    }
}

/**
 * The app's own copies of the sound files he chose, under names that say nothing. A copy nobody uses any more is
 * deleted.
 */
class SoundFiles(context: Context) {
    private val dir = File(context.filesDir, "sounds")

    fun uri(name: String): Uri = Uri.fromFile(File(dir, name))

    /**
     * Where the sound a contact names is, or null if it may not be played: one of the phone's is an address the phone
     * hands out, and a file is one of the copies here.
     */
    fun chosen(sound: PingSound, ref: String): Uri? =
        if (sound == PingSound.FILE) ref.takeIf(plain::matches)?.let(::uri)
        else Uri.parse(ref).takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }

    /** The name it was kept under, or null if it is longer than [MAX_BYTES] or empty. */
    fun keep(from: InputStream): String? {
        dir.mkdirs()
        val file = File(dir, UUID.randomUUID().toString())
        var size = 0L
        var whole = false
        try {
            file.outputStream().use { out ->
                val part = ByteArray(16 * 1024)
                while (size <= MAX_BYTES) {
                    val n = from.read(part)
                    if (n < 0) break
                    out.write(part, 0, n)
                    size += n
                }
            }
            whole = size in 1..MAX_BYTES
        } finally {
            if (!whole) file.delete()
        }
        return file.name.takeIf { whole }
    }

    fun delete(name: String) {
        File(dir, name).delete()
    }

    /** Deletes the copies older than [age] that nobody saved has. Nothing is touched while who is saved can't be read. */
    suspend fun tidy(repository: GuardRepository, age: Long = 0) {
        repository.awaitReady()
        if (repository.locked.value) return
        val people = repository.contacts.value
        // At a start, an empty list may only be a damaged one.
        if (age > 0 && people.isEmpty()) return
        withContext(Dispatchers.IO) {
            val used = people.filter { it.sound == PingSound.FILE }.mapNotNull { it.soundRef }.toSet()
            val before = System.currentTimeMillis() - age
            dir.listFiles()?.filter { it.name !in used && (age == 0L || it.lastModified() < before) }?.forEach { it.delete() }
        }
    }

    companion object {
        const val MAX_BYTES = 5L * 1024 * 1024
        const val DAY = 24 * 60 * 60_000L
        private val plain = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    }
}
