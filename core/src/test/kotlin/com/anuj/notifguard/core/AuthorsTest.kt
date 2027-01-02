package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** One notification of a hidden group, several people in it: each message is filed with whoever wrote it. */
class AuthorsTest {
    private val her = Samples.her.copy(includeGroups = true)
    private val zoya = Contact(
        id = 11, name = "Zoya", tier = Tier.PRIVATE, includeGroups = true,
        handles = listOf(Samples.name("Zoya", Samples.WA)),
    )
    private val aman = Contact(id = 12, name = "Aman", includeGroups = true, handles = listOf(Samples.name("Aman", Samples.WA)))

    private fun post(vararg lines: Pair<String, String>, at: Long = 1000) =
        Samples.waGroup(group = "Trek", sender = lines.last().first, text = lines.last().second, time = at)
            .copy(messages = lines.mapIndexed { i, (who, what) -> Samples.msg(who, what, 100L + i) })

    private fun decide(raw: RawNotification, contacts: List<Contact>, replay: Boolean = false) =
        DefaultGuardEngine().decide(raw, contacts, GuardSettings(), replay = replay)

    private fun Decision.parts() = listOf(this) + listOfNotNull(aside)
    private fun Decision.of(contact: Contact) = parts().single { it.contact?.id == contact.id }

    @Test
    fun `a second private person is heard and filed under their own name`() {
        val d = decide(post("Priya ❤️" to "one", "Zoya" to "two"), listOf(her, zoya))
        assertEquals(listOf("one"), d.of(her).newMessages.map { it.text })
        val theirs = d.of(zoya)
        assertEquals(listOf("two"), theirs.newMessages.map { it.text })
        assertEquals(listOf(AlertKind.PRIVATE, true, StoreIn.VAULT), listOf(theirs.alert, theirs.showBanner, theirs.storeIn))
        assertEquals(Shade.CANCEL, d.shade)
    }

    @Test
    fun `a picked person whose groups count is heard beside a private one, with none of the private words`() {
        val d = decide(post("Priya ❤️" to "secret", "Aman" to "lab at 3"), listOf(her, aman))
        val theirs = d.of(aman)
        assertEquals(listOf("lab at 3"), theirs.newMessages.map { it.text })
        assertEquals(listOf(AlertKind.PICKED, true, StoreIn.INBOX), listOf(theirs.alert, theirs.showBanner, theirs.storeIn))
        val raw = theirs.parsed.toString()
        assertFalse(raw, "Priya" in raw || "secret" in raw)
        assertEquals(listOf("secret"), d.of(her).newMessages.map { it.text })
    }

    @Test
    fun `replay files them apart without a sound`() {
        val d = decide(post("Priya ❤️" to "one", "Zoya" to "two", "Aman" to "three"), listOf(her, zoya, aman), replay = true)
        assertEquals(setOf(AlertKind.NONE), (listOf(d.alert) + d.asides.map { it.alert }).toSet())
        assertEquals(setOf(her.id, zoya.id, aman.id), (listOf(d.contact!!.id) + d.asides.map { it.contact!!.id }).toSet())
    }

    @Test
    fun `a stranger and a picked person whose groups don't count stay with the private one`() {
        val d = decide(post("Priya ❤️" to "one", "Zed" to "two", "Aman" to "three"), listOf(her, aman.copy(includeGroups = false)))
        assertEquals(listOf("one", "two", "three"), d.newMessages.map { it.text })
        assertEquals(null, d.aside)
    }
}
