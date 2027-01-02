package com.anuj.notifguard

import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.service.GitHubUpdates
import com.anuj.notifguard.service.REPO
import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The README says the internet is used for one thing. Whatever else of ours could reach it fails here. */
class NetworkTest {
    private val updates = GitHubUpdates::class.java.name.replace('.', '/')

    private val classes: Map<String, String> by lazy {
        listOf(GitHubUpdates::class.java, RawNotification::class.java).flatMap { ofOurs ->
            val place = File(ofOurs.protectionDomain.codeSource.location.toURI())
            if (place.isDirectory) {
                place.walk().filter { it.extension == "class" }.map { it.relativeTo(place).path to it.readBytes() }.toList()
            } else {
                ZipFile(place).use { zip ->
                    zip.entries().asSequence().filter { it.name.endsWith(".class") }.map { it.name to zip.getInputStream(it).readBytes() }.toList()
                }
            }
        // Names stand in a class file as they are, so reading it as plain text finds them.
        }.filter { it.first.startsWith("com/anuj/") }.associate { (name, bytes) -> name.removeSuffix(".class") to String(bytes, Charsets.ISO_8859_1) }
    }

    private fun using(vararg names: String) = classes.filter { (_, body) -> names.any { it in body } }.keys

    @Test fun `all of the app is looked at`() {
        assertTrue("${classes.size}", classes.size > 300)
        assertTrue(updates in classes)
        assertTrue(RawNotification::class.java.name.replace('.', '/') in classes)
    }

    @Test fun `only the update check can open a connection`() {
        val ways = using(
            "java/net/URL", "java/net/HttpURLConnection", "java/net/Socket", "java/net/ServerSocket", "java/net/Datagram",
            "java/net/MulticastSocket", "java/net/InetAddress", "java/net/http/", "javax/net/", "java/nio/channels/SocketChannel",
            "java/nio/channels/DatagramChannel", "java/nio/channels/AsynchronousSocketChannel", "android/net/http/", "android/net/LocalSocket",
            "android/net/ConnectivityManager", "android/net/DnsResolver", "android/webkit/", "android/app/DownloadManager", "okhttp", "io/ktor",
        ).filterNot { it == updates || it.startsWith("$updates$") }
        assertEquals(emptyList<String>(), ways)
    }

    /** A player fetches an address by itself, so the one place that hands it any is known, and refuses those. */
    @Test fun `only the sounds are given to a player`() {
        assertEquals(setOf("com/anuj/notifguard/service/SoundFilesKt"), using("setDataSource"))
    }

    /** The other two are opened by the browser or WhatsApp, and only by his tap. */
    @Test fun `no other address is written anywhere`() {
        val places = using("http://", "https://").map { it.substringBefore('$') }.toSet()
        assertEquals(setOf(updates, "com/anuj/notifguard/ui/screens/FeedbackScreenKt", "com/anuj/notifguard/service/ActionStoreKt"), places)
    }

    @Test fun `updates come from this project`() = assertEquals("anujpi/raku-android", REPO)
}
