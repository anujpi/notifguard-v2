package com.anuj.notifguard.core

import com.anuj.notifguard.core.Samples.everyone
import com.anuj.notifguard.core.Samples.her
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactForLogTest {
    private val engine = DefaultGuardEngine()
    private val jid = "919000011111@s.whatsapp.net"

    private fun assertClean(raw: RawNotification, vararg secrets: String) {
        val text = RawJson.encode(raw)
        (listOf("priya", "9000011111") + secrets).forEach { assertFalse("$it in $text", text.contains(it, ignoreCase = true)) }
    }

    @Test
    fun `private chat is masked but keeps its shape`() {
        val raw = Samples.waDm(name = "Priya ❤️", text = "miss you, 2nite?", jid = jid)
            .copy(people = listOf(RawPerson("Priya ❤️", uri = "content://c/1")), extras = mapOf("android.title" to "Priya ❤️"))
        val safe = engine.redactForLog(raw, everyone)
        assertClean(safe, "miss", "content://")
        assertEquals("Private", safe.title)
        assertEquals("Private", safe.messages.single().sender?.name)
        assertEquals("xxxx xxx, xxxxx?", safe.messages.single().text)
        assertEquals(raw.messages.single().time, safe.messages.single().time)
        assertTrue(safe.key.contains("Private"))
    }

    @Test
    fun `private activity is masked`() {
        assertClean(engine.redactForLog(Samples.igLike(), everyone), "liked")
    }

    @Test
    fun `summary lines naming the private person are masked and others kept`() {
        val safe = engine.redactForLog(Samples.waSummary("Priya: secret", "Mom: call me"), everyone)
        assertClean(safe, "secret")
        assertEquals(listOf("Private: xxxxxx", "Mom: call me"), safe.textLines)
    }

    @Test
    fun `private messages in a normal group are masked`() {
        val raw = Samples.waGroup(group = "Trek").copy(
            messages = listOf(Samples.msg("Priya", "secret", 1), Samples.msg("Aman", "hello", 2)),
        )
        val safe = engine.redactForLog(raw, everyone)
        assertClean(safe, "secret")
        assertEquals(listOf("xxxxxx", "hello"), safe.messages.map { it.text })
    }

    @Test
    fun `her newest words in a normal group are masked wherever android repeats them`() {
        val raw = Samples.waGroup(group = "Trek").copy(
            messages = listOf(Samples.msg("Aman", "hello", 1), Samples.msg("Priya", "secret", 2)),
            text = "secret", bigText = "secret", textLines = listOf("secret"),
        )
        assertClean(engine.redactForLog(raw, everyone), "secret")
    }

    @Test
    fun `private group with groups too is fully masked`() {
        val raw = Samples.waGroup(group = "Trek", sender = "Priya", text = "secret")
        assertClean(engine.redactForLog(raw, listOf(her.copy(includeGroups = true))), "secret")
    }

    @Test
    fun `everyone else is logged as is`() {
        val raw = Samples.waDm()
        assertEquals(raw, engine.redactForLog(raw, everyone))
        assertEquals(raw, engine.redactForLog(raw, listOf(Samples.rahul)))
    }
}
