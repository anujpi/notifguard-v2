package com.anuj.notifguard.service

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.Person
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.service.notification.StatusBarNotification
import com.anuj.notifguard.Fake
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.data.Box
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowContentResolver

/** One saved contact, answering like the phone's own provider. */
private class FakeContacts : ContentProvider() {
    val queries = AtomicInteger()
    @Volatile var numbers = listOf("+919876543210" to "+91 98765 43210", null to "022 2345 6789")

    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor {
        queries.incrementAndGet()
        val rows = MatrixCursor(projection!!)
        val path = uri.pathSegments
        if (path.first() == "contacts") {
            if (path.last() == "7" || path.last() == "0r7-3F2D") rows.addRow(arrayOf<Any>(7L))
        } else {
            check("${uri.path}" == Phone.CONTENT_URI.path && args!!.single() == "7")
            numbers.forEach { (normal, shown) -> rows.addRow(arrayOf(normal, shown)) }
        }
        return rows
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}

@RunWith(RobolectricTestRunner::class)
class ContactPhonesTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val provider = FakeContacts()
    private val phones = ContactPhones(app)
    private val link = "content://com.android.contacts/contacts/lookup/0r7-3F2D/7"

    @Before
    fun setUp() {
        ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, provider)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
    }

    private fun roommateWrites(text: String): StatusBarNotification {
        val sbn = Fake.whatsApp("Aarav Hostel", Fake.Line("Aarav Hostel", text, text.hashCode().toLong()), jid = "919812345678001@lid")
        sbn.notification.extras.putParcelableArrayList(
            Notification.EXTRA_PEOPLE_LIST, arrayListOf(Person.Builder().setUri(link).build()),
        )
        return sbn
    }

    @Test
    fun `a contact link becomes its numbers, and is read once`() {
        assertEquals(listOf("9876543210", "2223456789"), phones(link))
        val asked = provider.queries.get()
        assertEquals(2, phones(link).size)
        assertEquals(asked, provider.queries.get())
        assertEquals(2, phones("content://com.android.contacts/contacts/lookup/0r7-3F2D").size)
        assertEquals(emptyList<String>(), phones("content://com.android.contacts/contacts/lookup/gone/9"))
    }

    @Test
    fun `a changed contact is read again`() {
        phones(link)
        provider.numbers = listOf("+911111122222" to "11111 22222")
        app.contentResolver.notifyChange(ContactsContract.Contacts.CONTENT_URI, null)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        // Meanwhile the old answer is given at once, so no message waits for it.
        val meanwhile = phones(link)
        assertTrue("$meanwhile", meanwhile in listOf(listOf("9876543210", "2223456789"), listOf("1111122222")))
        repeat(200) { if (phones(link) != listOf("1111122222")) Thread.sleep(10) }
        assertEquals(listOf("1111122222"), phones(link))
    }

    @Test
    fun `changes that follow one another are read once more at the end, not each time`() {
        val phones = ContactPhones(app, gapMillis = 1_000)
        phones(link)
        fun change() {
            app.contentResolver.notifyChange(ContactsContract.Contacts.CONTENT_URI, null)
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        val before = provider.queries.get()
        // The first is read at once: two questions of the provider.
        change()
        repeat(200) { if (provider.queries.get() < before + 2) Thread.sleep(10) }
        assertEquals(before + 2, provider.queries.get())
        repeat(5) { change() }
        Thread.sleep(200)
        assertEquals("held back", before + 2, provider.queries.get())
        repeat(300) { if (provider.queries.get() < before + 4) Thread.sleep(10) }
        Thread.sleep(200)
        assertEquals("one look for all five", before + 4, provider.queries.get())
    }

    @Test
    fun `nothing is read without permission, and it works as soon as it is given`() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        assertEquals(emptyList<String>(), phones(link))
        assertEquals(0, provider.queries.get())
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        assertEquals(2, phones(link).size)
    }

    @Test
    fun `links to anything but a saved contact are not opened`() {
        listOf(
            "content://com.evil.app/contacts/lookup/0r7-3F2D/7", "content://10@com.android.contacts/contacts/7",
            "content://com.android.contacts/data/7", "content://com.android.contacts/contacts/lookup/encoded", "tel:123", "", "junk",
        ).forEach { assertEquals(it, emptyList<String>(), phones(it)) }
        assertEquals(0, provider.queries.get())
    }

    @Test
    fun `a roommate linked by number pings and lands in the inbox`() {
        val roommate = Contact(name = "Roomie", handles = listOf(Handle(AppNames.WHATSAPP, HandleType.PHONE, "98765 43210")))
        val rig = Rig(roommate, phonesOf = phones)
        rig.post(roommateWrites("dinner?"))
        assertEquals(listOf("Roomie"), rig.pinged)
        assertEquals("dinner?", rig.box(Box.INBOX).single().text)
        assertTrue(rig.box(Box.QUIET).isEmpty())
    }

    @Test
    fun `contacts are left alone when nobody is linked by number`() {
        val rig = Rig(Contact(name = "Rahul", handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Rahul"))), phonesOf = phones)
        rig.post(roommateWrites("dinner?"))
        assertEquals(0, provider.queries.get())
        assertEquals(1, rig.box(Box.QUIET).size)
    }
}
