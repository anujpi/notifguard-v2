package com.anuj.notifguard.service

import com.anuj.notifguard.COLLEGE
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.DefaultGuardEngine
import com.anuj.notifguard.core.Expect
import com.anuj.notifguard.core.RawJson
import com.anuj.notifguard.core.RawMessage
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.RawPerson
import com.anuj.notifguard.core.Sample
import com.anuj.notifguard.ui.screens.testExport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What "Share for testing" gives away, and whether it still replays. */
@RunWith(RobolectricTestRunner::class)
class TestExportTest {
    private val link = "content://com.android.contacts/contacts/lookup/3069r1-4F57/437"

    private fun whatsApp(chat: String, name: String, text: String, at: Long, group: String? = null, uri: String? = null) = RawNotification(
        key = "0|${AppNames.WHATSAPP}|1|$chat|10234", packageName = AppNames.WHATSAPP, id = 1, tag = chat, postTime = at,
        category = "msg", shortcutId = chat, title = group?.let { "$it: $name" } ?: name, text = text,
        conversationTitle = group, isGroupConversation = group != null,
        messages = listOf(RawMessage(text, at, RawPerson(name, uri = uri))), people = listOfNotNull(uri?.let { RawPerson(uri = it) }),
    )

    @Test
    fun `an export holds nothing that was written and replays to the same decisions`() {
        val rig = Rig(PRIYA, RAHUL, COLLEGE, phonesOf = { if (it == link) listOf("9876543210") else emptyList() }) {
            it.copy(debugLogging = true)
        }
        val hidden = whatsApp("65500000000001@lid", "Zebedee", "marmalade tonight", 1_000, uri = link)
        rig.post(hidden)
        rig.post(hidden.copy(postTime = 2_000))
        rig.post(whatsApp("919812300000@s.whatsapp.net", "Rahul", "otp 482913", 3_000))
        rig.post(whatsApp("120363000000000001@g.us", "Quillon", "Priya said marmalade", 4_000, group = "CSE B 2027"))
        rig.post(whatsApp("65500000000002@lid", "Quillon", "marmalade", 5_000))

        val entries = rig.log().sortedBy { it.id }
        assertEquals(5, entries.size)
        // The log itself still masks the private person, and the copy in it was made-up from the start.
        entries.forEach { entry ->
            val stored = RawJson.encodeSamples(listOf(entry.sample!!))
            listOf("Zebedee", "marmalade", "Priya", "9876543210", "3069r1").forEach { assertFalse(it, stored.contains(it, ignoreCase = true)) }
        }
        val out = testExport(entries)
        listOf(
            "Zebedee", "marmalade", "Priya", "Rahul", "Quillon", "CSE", "2027", "otp", "482913", "9876543210", "9812300000",
            "65500000000001", "3069r1", "priya_x",
        ).forEach { assertFalse("$it in $out", out.contains(it, ignoreCase = true)) }
        assertTrue(""""decision": "private-direct"""" in out && "NotifGuard: " in out)

        val samples = RawJson.decodeSamples(out)
        val engine = DefaultGuardEngine()
        samples.forEach { sample: Sample ->
            val case = sample.cases.single()
            val got = Expect.of(engine.decide(sample.raw, case.contacts, case.settings, case.active, case.replay))
            assertEquals(case.expect, got)
        }
        assertEquals(
            listOf("private-direct", "private-direct", "picked-direct", "picked-group", "silenced"),
            samples.map { it.cases.single().expect.reason },
        )
    }

    @Test
    fun `an entry from before has no copy and is left out`() {
        val rig = Rig(RAHUL)
        kotlinx.coroutines.runBlocking { rig.repository.logRaw(RawNotification("k", "p", title = "Rahul"), "silenced") }
        assertEquals("[]", testExport(rig.log()))
    }
}
