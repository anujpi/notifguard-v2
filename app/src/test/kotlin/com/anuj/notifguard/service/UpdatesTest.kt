package com.anuj.notifguard.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSigningInfo

@RunWith(RobolectricTestRunner::class)
class UpdatesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val file = File(context.cacheDir, "update/raku.apk")
    private val apk = "an apk".toByteArray()
    private val sum = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    private val asked = mutableListOf<URL>()
    private val web = HashMap<String, () -> Answer>()
    private var verdict: String? = null
    private var now = 1_800_000_000_000L

    private fun updates() = GitHubUpdates(
        context,
        { asked += it; (web[it.toString()] ?: throw IOException("offline"))() },
        CoroutineScope(Dispatchers.Unconfined), { now }, { verdict },
    )

    private val latest = "https://api.github.com/repos/anujpi/notifguard-v2/releases/latest"
    private val download = "https://github.com/anujpi/notifguard-v2/releases/download/v9.1.0/Raku.apk"
    private fun answer(code: Int, body: ByteArray = ByteArray(0), moved: String? = null) = { Answer(code, moved, body.inputStream()) }

    private fun release(tag: String = "v9.1.0", digest: String? = "sha256:$sum", name: String = "Raku.apk") = """
        {"tag_name":"$tag","body":"words","assets":[
          {"name":"notes.txt","size":1,"browser_download_url":"https://github.com/notes"},
          {"name":"$name","size":${apk.size},"digest":${digest?.let { "\"$it\"" }},"browser_download_url":"$download"}]}
    """.trimIndent().toByteArray()

    private fun found(): GitHubUpdates {
        web[latest] = answer(200, release())
        return updates().also { it.look() }
    }

    @Test fun `no releases yet is the same as nothing newer`() {
        web[latest] = answer(404)
        val updates = updates()
        updates.look()
        assertEquals(UpdateState.Newest, updates.state.value)
    }

    @Test fun `a newer one is found, an older or the same isn't, nor one without an apk`() {
        assertEquals(UpdateState.Found(Release("9.1.0", download, 6, sum)), found().state.value)
        listOf(release("v1.0.0"), release("nightly"), release(name = "source.zip"), "{}".toByteArray()).forEach {
            web[latest] = answer(200, it)
            assertEquals(UpdateState.Newest, updates().also { u -> u.look() }.state.value)
        }
    }

    @Test fun `a repository that was renamed is still found`() {
        val moved = "https://api.github.com/repositories/42/releases/latest"
        web[latest] = answer(301, moved = moved)
        web[moved] = answer(200, release())
        assertTrue(updates().also { it.look() }.state.value is UpdateState.Found)
    }

    @Test fun `versions are compared number by number`() {
        assertTrue(GitHubUpdates.isNewer("1.10.0", "1.9.9"))
        assertTrue(GitHubUpdates.isNewer("1.5.1", "1.5"))
        assertFalse(GitHubUpdates.isNewer("1.5.0", "1.5"))
        assertFalse(GitHubUpdates.isNewer("1.4.9", "1.5.0"))
        assertFalse(GitHubUpdates.isNewer("latest", "1.5.0"))
        assertFalse(GitHubUpdates.isNewer("99999999999", "1.5.0"))
    }

    @Test fun `without a connection a look says so, and the daily one says nothing`() {
        val updates = updates()
        updates.look()
        assertEquals(UpdateState.Failed("Couldn't reach GitHub. Try again later."), updates.state.value)
        val quiet = updates()
        quiet.lookNowAndThen()
        assertEquals(UpdateState.Unknown, quiet.state.value)
    }

    @Test fun `by itself it looks once a day, and not at all when switched off`() {
        web[latest] = answer(404)
        updates().lookNowAndThen()
        updates().lookNowAndThen()
        assertEquals(1, asked.size)
        now += 25 * 3_600_000L
        updates().lookNowAndThen()
        assertEquals(2, asked.size)
        now -= 1000 * 3_600_000L
        updates().lookNowAndThen()
        assertEquals("the clock was put back", 3, asked.size)
        updates().setAuto(false)
        now += 2000 * 3_600_000L
        updates().lookNowAndThen()
        assertEquals(3, asked.size)
    }

    @Test fun `it is downloaded from where GitHub keeps it, checked, and handed to Android`() {
        val updates = found()
        val kept = "https://release-assets.githubusercontent.com/x?sig=1"
        web[download] = answer(302, moved = kept)
        web[kept] = answer(200, apk)
        assertNull(updates.installIntent())
        updates.download()
        assertTrue(updates.state.value is UpdateState.Ready)
        val phone = shadowOf(context.packageManager)
        phone.setCanRequestPackageInstalls(false)
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, updates.installIntent()!!.action)
        phone.setCanRequestPackageInstalls(true)
        val install = updates.installIntent()!!
        assertEquals(Intent.ACTION_VIEW, install.action)
        assertEquals("content", install.data!!.scheme)
        assertTrue(install.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals("an apk", context.contentResolver.openInputStream(install.data!!)!!.reader().readText())
    }

    @Test fun `nowhere but GitHub is ever asked`() {
        val updates = found()
        listOf("https://evil.example/a.apk", "http://github.com/a.apk", "https://github.com.evil.example/a").forEach { elsewhere ->
            asked.clear()
            web[download] = answer(302, moved = elsewhere)
            web[elsewhere] = answer(200, apk)
            updates.download()
            assertTrue(updates.state.value is UpdateState.Failed)
            assertEquals(listOf(URL(download)), asked)
            assertFalse(file.exists())
        }
    }

    @Test fun `a damaged or wrongly signed one is deleted, and can be tried again`() {
        val updates = found()
        web[download] = answer(200, "something else".toByteArray())
        updates.download()
        assertEquals("The download was damaged. Try again.", (updates.state.value as UpdateState.Failed).why)
        assertFalse(file.exists())
        verdict = "not his"
        web[download] = answer(200, apk)
        updates.download()
        assertEquals("not his", (updates.state.value as UpdateState.Failed).why)
        assertFalse(file.exists())
        assertNull(updates.installIntent())
        verdict = null
        updates.download()
        assertTrue(updates.state.value is UpdateState.Ready)
    }

    private fun info(name: String, code: Long, vararg keys: String) = PackageInfo().apply {
        packageName = name
        longVersionCode = code
        signingInfo = Shadow.newInstanceOf(SigningInfo::class.java).also {
            Shadow.extract<ShadowSigningInfo>(it).setSignatures(keys.map(::Signature).toTypedArray())
        }
    }

    @Test fun `only this app, newer and with the same key, passes`() {
        val here = info("app", 5, "aa")
        assertNull(GitHubUpdates.refused(info("app", 6, "aa"), here))
        listOf(null, info("app", 6, "bb"), info("app", 6), info("app", 6, "aa", "bb"), info("other", 6, "aa"), info("app", 5, "aa"), info("app", 4, "aa"))
            .forEach { assertNotNull(GitHubUpdates.refused(it, here)) }
    }
}
