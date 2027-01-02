package com.anuj.notifguard.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Where the app lives on GitHub. Copies already installed keep the old one after a rename, and GitHub sends them on. */
const val REPO = "anujpi/notifguard-v2"

/** A version on GitHub that is newer than this one. [sha256] is GitHub's own, where it gives one. */
data class Release(val version: String, val apk: String, val size: Long, val sha256: String? = null)

sealed interface UpdateState {
    /** Not looked yet since the app started. */
    data object Unknown : UpdateState
    data object Looking : UpdateState

    /** Nothing newer, which is also how it is before the first release. */
    data object Newest : UpdateState
    data class Found(val release: Release) : UpdateState
    data class Loading(val release: Release, val percent: Int) : UpdateState

    /** Downloaded and checked. */
    data class Ready(val release: Release) : UpdateState

    /** [release] can be tried again. */
    data class Failed(val why: String, val release: Release? = null) : UpdateState
}

/** What the screens need to offer a new version. */
interface Updates {
    val state: StateFlow<UpdateState>
    val auto: StateFlow<Boolean>
    fun setAuto(on: Boolean)
    fun look()

    /** The same by itself, at most once a day and only if he lets it. Says nothing when it fails. */
    fun lookNowAndThen()
    fun download()

    /** Android's own question whether to install it, or its page to allow this app to ask. Null if there is nothing to install. */
    fun installIntent(): Intent?

    /** Whether Android lets this app ask. */
    fun mayInstall(): Boolean
}

/** One answer from the web. */
class Answer(val code: Int, val moved: String?, val body: InputStream, private val done: () -> Unit = {}) : AutoCloseable {
    override fun close() {
        runCatching { body.close() }
        done()
    }
}

/**
 * The only thing in the app that uses the internet. It reads the releases of this app on GitHub and downloads one,
 * and nothing is sent along: no name, no number, nothing about the phone. GitHub sees the address it is asked from.
 */
class GitHubUpdates(
    context: Context,
    private val get: (URL) -> Answer = ::ask,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clock: () -> Long = System::currentTimeMillis,
    private val trusted: (File) -> String? = { refused(context, it) },
) : Updates {
    private val app = context.applicationContext
    private val kept = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val file = File(app.cacheDir, "update/raku.apk")
    private val installed = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull().orEmpty()
    private val current = MutableStateFlow<UpdateState>(UpdateState.Unknown)
    private val allowed = MutableStateFlow(kept.getBoolean(AUTO, true))
    private var working: Job? = null

    override val state = current.asStateFlow()
    override val auto = allowed.asStateFlow()

    override fun setAuto(on: Boolean) {
        kept.edit().putBoolean(AUTO, on).apply()
        allowed.value = on
    }

    override fun look() = work { find(quiet = false) }

    override fun lookNowAndThen() {
        if (!allowed.value || current.value != UpdateState.Unknown) return
        // A clock that was put back must not stop it for good.
        if (clock() - kept.getLong(LOOKED, 0) in 0 until EVERY_MILLIS) return
        work { find(quiet = true) }
    }

    override fun download() {
        val release = when (val now = current.value) {
            is UpdateState.Found -> now.release
            is UpdateState.Failed -> now.release
            else -> null
        } ?: return
        work { load(release) }
    }

    @Synchronized
    private fun work(what: () -> Unit) {
        if (working?.isActive == true) return
        working = scope.launch { what() }
    }

    private fun find(quiet: Boolean) {
        current.value = UpdateState.Looking
        current.value = runCatching {
            // Whatever was downloaded before is this version by now, or an older one.
            file.delete()
            val release = fetch(URL(LATEST)) { answer ->
                when (answer.code) {
                    HttpURLConnection.HTTP_OK -> newer(answer.body.readAtMost(MAX_TEXT).decodeToString(), installed)
                    // Nothing has been released yet.
                    HttpURLConnection.HTTP_NOT_FOUND -> null
                    else -> throw IOException("${answer.code}")
                }
            }
            kept.edit().putLong(LOOKED, clock()).apply()
            release?.let { UpdateState.Found(it) } ?: UpdateState.Newest
        }.getOrElse { if (quiet) UpdateState.Unknown else UpdateState.Failed("Couldn't reach GitHub. Try again later.") }
    }

    private fun load(release: Release) {
        current.value = UpdateState.Loading(release, 0)
        val why = runCatching {
            file.parentFile?.mkdirs()
            val sum = MessageDigest.getInstance("SHA-256")
            fetch(URL(release.apk)) { answer ->
                if (answer.code != HttpURLConnection.HTTP_OK) throw IOException("${answer.code}")
                file.outputStream().use { out ->
                    val part = ByteArray(64 * 1024)
                    var size = 0L
                    while (true) {
                        val n = answer.body.read(part)
                        if (n < 0) break
                        size += n
                        if (size > MAX_APK) throw IOException("too big")
                        sum.update(part, 0, n)
                        out.write(part, 0, n)
                        if (release.size > 0) current.value = UpdateState.Loading(release, (size * 100 / release.size).toInt().coerceIn(0, 100))
                    }
                }
            }
            val got = sum.digest().joinToString("") { "%02x".format(it) }
            if (release.sha256 != null && !release.sha256.equals(got, ignoreCase = true)) "The download was damaged. Try again." else trusted(file)
        }.getOrElse { "The download didn't finish. Try again." }
        if (why != null) file.delete()
        current.value = if (why == null) UpdateState.Ready(release) else UpdateState.Failed(why, release)
    }

    /** Follows GitHub to where it keeps its files, and nowhere else. */
    private fun <T> fetch(from: URL, use: (Answer) -> T): T {
        var at = from
        repeat(MAX_MOVES) {
            if (at.protocol != "https" || at.host !in HOSTS) throw IOException("not GitHub")
            get(at).use { answer ->
                if (answer.code !in 300..399) return use(answer)
                at = URL(at, answer.moved ?: throw IOException("moved nowhere"))
            }
        }
        throw IOException("moved too often")
    }

    override fun mayInstall() = app.packageManager.canRequestPackageInstalls()

    override fun installIntent(): Intent? {
        if (current.value !is UpdateState.Ready || !file.exists()) return null
        if (!mayInstall()) return Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(FileProvider.getUriForFile(app, "${app.packageName}.files", file), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    companion object {
        private const val LATEST = "https://api.github.com/repos/$REPO/releases/latest"
        private val HOSTS = setOf("api.github.com", "github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")
        private const val AUTO = "auto"
        private const val LOOKED = "looked"
        private const val EVERY_MILLIS = 24 * 60 * 60_000L
        private const val MAX_MOVES = 5
        private const val MAX_TEXT = 1024 * 1024
        private const val MAX_APK = 100L * 1024 * 1024

        /** The release GitHub's [answer] describes, if it is newer than [installed] and has an APK. */
        internal fun newer(answer: String, installed: String): Release? {
            val release = Json.parseToJsonElement(answer).jsonObject
            val version = release.text("tag_name")?.removePrefix("v") ?: return null
            if (!isNewer(version, installed)) return null
            val apk = release["assets"]?.jsonArray.orEmpty().map { it.jsonObject }
                .firstOrNull { it.text("name")?.endsWith(".apk", ignoreCase = true) == true } ?: return null
            return Release(
                version,
                apk.text("browser_download_url") ?: return null,
                apk["size"]?.jsonPrimitive?.longOrNull ?: 0,
                apk.text("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
            )
        }

        private fun JsonObject.text(name: String) = get(name)?.jsonPrimitive?.contentOrNull

        internal fun isNewer(version: String, installed: String): Boolean {
            val a = numbers(version) ?: return false
            val b = numbers(installed) ?: return false
            for (i in 0 until maxOf(a.size, b.size)) {
                val difference = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
                if (difference != 0) return difference > 0
            }
            return false
        }

        private fun numbers(version: String): List<Int>? =
            Regex("""\d+(\.\d+)*""").matchAt(version, 0)?.value?.split('.')?.map { it.toIntOrNull() ?: return null }

        /** Why [file] must not be installed, or null. Android asks the same again, but only after his tap. */
        @Suppress("DEPRECATION")
        private fun refused(context: Context, file: File): String? {
            val packages = context.packageManager
            return refused(
                packages.getPackageArchiveInfo(file.path, PackageManager.GET_SIGNING_CERTIFICATES),
                packages.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES),
            )
        }

        internal fun refused(new: PackageInfo?, here: PackageInfo): String? = when {
            new == null -> "The download can't be read. Try again."
            new.packageName != here.packageName || signers(new).isEmpty() || signers(new) != signers(here) ->
                "It isn't signed with the same key as this app, so it was deleted."
            new.longVersionCode <= here.longVersionCode -> "It is no newer than this app, so it was deleted."
            else -> null
        }

        private fun signers(info: PackageInfo): Set<String> =
            info.signingInfo?.apkContentsSigners.orEmpty().map { it.toCharsString() }.toSet()

        private fun InputStream.readAtMost(limit: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val part = ByteArray(16 * 1024)
            while (true) {
                val n = read(part)
                if (n < 0) return out.toByteArray()
                out.write(part, 0, n)
                if (out.size() > limit) throw IOException("too long")
            }
        }

        private fun ask(url: URL): Answer {
            val connection = url.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            // Android's own would name the phone's model.
            connection.setRequestProperty("User-Agent", "Raku")
            val code = connection.responseCode
            return Answer(code, connection.getHeaderField("Location"), if (code < 400) connection.inputStream else "".byteInputStream(), connection::disconnect)
        }
    }
}
