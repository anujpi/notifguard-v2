package com.anuj.notifguard.core

import com.anuj.notifguard.core.Samples.IG
import com.anuj.notifguard.core.Samples.WA
import com.anuj.notifguard.core.Samples.everyone
import com.anuj.notifguard.core.Samples.gang
import com.anuj.notifguard.core.Samples.her
import com.anuj.notifguard.core.Samples.mom
import com.anuj.notifguard.core.Samples.rahul
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultIdentityMatcherTest {
    private val parser = DefaultNotificationParser()
    private val matcher = DefaultIdentityMatcher()

    private fun match(raw: RawNotification, contacts: List<Contact> = everyone) = matcher.match(parser.parse(raw), contacts)

    @Test
    fun `one person across three apps`() {
        val phone = rahul.copy(handles = rahul.handles + Handle(null, HandleType.PHONE, "9876543210"))
        assertEquals(phone, match(Samples.waDm(), listOf(phone))?.contact)
        assertEquals(phone, match(Samples.igDm(), listOf(phone))?.contact)
        assertEquals(phone, match(Samples.ringing(), listOf(phone))?.contact)
    }

    @Test
    fun `strongest handle wins`() {
        val byId = rahul.copy(id = 9, handles = listOf(Handle(WA, HandleType.SHORTCUT_ID, Samples.RAHUL_JID)))
        val found = match(Samples.waDm(), listOf(rahul, byId))
        assertEquals(9L, found?.contact?.id)
        assertEquals(HandleType.SHORTCUT_ID, found?.via)
    }

    @Test
    fun `private wins a tie`() {
        val twin = rahul.copy(id = 9, tier = Tier.PRIVATE)
        assertEquals(9L, match(Samples.waDm(), listOf(rahul, twin))?.contact?.id)
        assertEquals(9L, match(Samples.waDm(), listOf(twin, rahul))?.contact?.id)
    }

    @Test
    fun `names are never matched by substring`() {
        assertNull(match(Samples.waDm(name = "Rahul Sharma", jid = null)))
    }

    @Test
    fun `handles stay within their app`() {
        assertNull(match(Samples.app(AppNames.SAMSUNG_MESSAGES, "Rahul", "hi", "msg")))
    }

    @Test
    fun `disabled contacts are ignored`() {
        assertNull(match(Samples.waDm(), listOf(rahul.copy(enabled = false))))
    }

    @Test
    fun `private person is found by their name alone`() {
        assertEquals(her, match(Samples.waDm(name = "~Priya (2 messages)", jid = null))?.contact)
    }

    @Test
    fun `private person is found by a people uri alone`() {
        val secret = her.copy(handles = listOf(Handle(null, HandleType.CONTACT_URI, "content://contacts/7")))
        val raw = Samples.waDm(name = "Someone", jid = null)
            .copy(people = listOf(RawPerson(uri = "content://contacts/7")))
        assertEquals(secret, match(raw, listOf(secret))?.contact)
    }

    @Test
    fun `group handles match groups and never people`() {
        val found = match(Samples.waGroup(sender = "Stranger"))
        assertEquals(gang, found?.contact)
        assertEquals(false, found?.inGroup)
        assertNull(match(Samples.waDm(name = "College Gang", jid = null), listOf(gang)))
    }

    @Test
    fun `person handles never match a group title`() {
        assertNull(match(Samples.waGroup(group = "Rahul", sender = "Stranger"), listOf(rahul)))
    }

    @Test
    fun `picked group beats a picked person inside it`() {
        assertEquals(gang, match(Samples.waGroup())?.contact)
    }

    @Test
    fun `picked person inside another group`() {
        val found = match(Samples.waGroup(group = "Trek"))
        assertEquals(rahul, found?.contact)
        assertEquals(true, found?.inGroup)
    }

    @Test
    fun `private speaker in a group counts only with groups too`() {
        val raw = Samples.waGroup(sender = "Priya")
        assertEquals(gang, match(raw)?.contact)
        assertNull(match(Samples.waGroup(group = "Trek", sender = "Priya")))
        val strict = her.copy(includeGroups = true)
        assertEquals(strict, match(raw, listOf(gang, strict))?.contact)
    }

    @Test
    fun `only the latest speaker counts, but a private one as long as their message is still there`() {
        val strict = her.copy(includeGroups = true)
        val raw = Samples.waGroup(group = "Trek").copy(
            messages = listOf(Samples.msg("Priya", "a", 1), Samples.msg("Aman", "b", 2)),
        )
        assertEquals(strict, match(raw, listOf(strict))?.contact)
        assertNull(match(raw, listOf(her)))
        assertNull(match(raw, listOf(her.copy(tier = Tier.PICKED, includeGroups = true))))
    }

    @Test
    fun `missed call list naming the private person`() {
        val raw = Samples.missedCall("", title = "2 missed calls").copy(textLines = listOf("Mom", "Priya"))
        assertEquals(her, match(raw)?.contact)
    }

    @Test
    fun `summaries are not attributed`() {
        assertNull(match(Samples.waSummary("Mom: call me")))
    }

    @Test
    fun `handles for linking a whatsapp chat`() {
        val handles = matcher.handlesFor(parser.parse(Samples.waDm()))
        assertEquals(
            listOf(HandleType.SHORTCUT_ID, HandleType.PHONE, HandleType.NAME),
            handles.map { it.type },
        )
        val linked = Contact(name = "x", handles = listOf(handles.last()))
        assertEquals(linked, match(Samples.waDm(jid = null), listOf(linked))?.contact)
    }

    @Test
    fun `handles for linking a group and its speaker`() {
        val handles = matcher.handlesFor(parser.parse(Samples.waGroup()))
        assertEquals(listOf(Samples.GANG_JID), handles.filter { it.type == HandleType.SHORTCUT_ID }.map { it.value })
        assertEquals(listOf("College Gang", "Rahul"), handles.filter { it.type == HandleType.NAME }.map { it.value })
    }

    @Test
    fun `handles for instagram and unsaved numbers`() {
        assertEquals(listOf(Handle(IG, HandleType.USERNAME, "rahul_x")), matcher.handlesFor(parser.parse(Samples.igDm())))
        assertEquals(
            listOf(Handle(Samples.DIALER, HandleType.PHONE, "9876543210")),
            matcher.handlesFor(parser.parse(Samples.missedCall("+91 98765 43210"))),
        )
        assertTrue(matcher.handlesFor(parser.parse(Samples.waSummary("Mom: hi"))).isEmpty())
    }

    @Test
    fun `missed call from mom`() {
        assertEquals(mom, match(Samples.missedCall())?.contact)
    }
}
