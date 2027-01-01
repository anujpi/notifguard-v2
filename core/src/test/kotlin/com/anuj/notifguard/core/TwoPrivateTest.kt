package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nothing in the engine may stop at the first private person. */
class TwoPrivateTest {
    private val engine = DefaultGuardEngine()
    private val people = listOf("Priya", "Zoya").mapIndexed { i, name ->
        Contact(i + 1L, name, tier = Tier.PRIVATE, handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, name)))
    }

    private fun summary(vararg lines: String) = RawNotification(
        "s", AppNames.WHATSAPP, title = "WhatsApp", text = "${lines.size} new messages", textLines = lines.toList(),
        groupKey = "g", isGroupSummary = true,
    )

    private fun direct(name: String) = RawNotification(
        name, AppNames.WHATSAPP, title = name, text = "hello", category = "msg", groupKey = "g", postTime = 10,
        messages = listOf(RawMessage("hello", 10, RawPerson(name))),
    )

    @Test
    fun `either is hidden under their own name`() {
        for (c in people) {
            val decision = engine.decide(direct(c.name), people, GuardSettings(), emptyList(), false)
            assertEquals(Shade.CANCEL to c.id, decision.shade to decision.contact?.id)
        }
    }

    @Test
    fun `a summary naming either or both goes once only private chats are under it`() {
        val children = people.map { direct(it.name) }
        for (s in listOf(summary("Zoya: hi"), summary("Priya: hi", "Zoya: yo"))) {
            assertEquals(listOf("s"), engine.leakingSummaries(children + s, people))
            assertEquals(emptyList<String>(), engine.leakingSummaries(children + direct("Mum") + s, people))
        }
    }

    @Test
    fun `the log names neither`() {
        val log = RawJson.encode(engine.redactForLog(summary("Priya: hi", "Zoya: yo", "Mum: dinner"), people))
        assertFalse(log, log.contains("Priya") || log.contains("Zoya"))
        assertTrue(log, log.contains("Mum"))
    }
}
