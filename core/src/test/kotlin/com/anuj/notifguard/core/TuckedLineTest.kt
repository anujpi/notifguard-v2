package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** WhatsApp's one line for all chats, from somebody he didn't pick, with Quiet mode on. */
class TuckedLineTest {
    private val quiet = GuardSettings(othersMode = OthersMode.TUCK_AWAY)

    private fun line(person: RawPerson?) = RawNotification(
        key = "0|${Samples.WA}|1|line|10100", packageName = Samples.WA, category = "msg", title = "WhatsApp",
        text = "7 messages from 4 chats", people = listOfNotNull(person), shortcutId = null, postTime = 5000,
    )

    private fun decide(raw: RawNotification) = DefaultGuardEngine().decide(raw, Samples.everyone, quiet)

    @Test
    fun `a line that says who wrote is kept in the quiet box without words`() {
        val d = decide(line(RawPerson("Zed")))
        assertEquals(Shade.CANCEL to StoreIn.QUIET, d.shade to d.storeIn)
        assertEquals(listOf(WORDLESS), d.newMessages.map { it.text })
        assertEquals("Zed", d.parsed.sender?.name)
        assertEquals(listOf(AlertKind.NONE, null), listOf(d.alert, d.contact))
    }

    @Test
    fun `a line that names nobody stays in the shade`() {
        val d = decide(line(null))
        assertEquals(Shade.KEEP to StoreIn.NONE, d.shade to d.storeIn)
    }
}
