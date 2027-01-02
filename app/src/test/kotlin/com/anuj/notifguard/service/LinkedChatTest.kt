package com.anuj.notifguard.service

import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.OthersMode
import com.anuj.notifguard.core.RawMessage
import com.anuj.notifguard.core.RawNotification
import com.anuj.notifguard.core.RawPerson
import com.anuj.notifguard.core.linking
import com.anuj.notifguard.data.Box
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LinkedChatTest {
    private val rahul = Contact(name = "Rahul", handles = listOf(Handle(AppNames.WHATSAPP, HandleType.NAME, "Rahul Sharma")))

    private fun newNumber(text: String, time: Long) = RawNotification(
        key = "0|com.whatsapp|1|new|10234", packageName = AppNames.WHATSAPP, postTime = time,
        category = "msg", template = "android.app.Notification\$MessagingStyle", title = "Rahul S", text = text,
        shortcutId = "919999900000@s.whatsapp.net", messages = listOf(RawMessage(text, time, RawPerson("Rahul S"))),
    )

    @Test fun `what the box learnt of a chat is enough for its next message to get through`() {
        val rig = Rig(rahul) { it.copy(othersMode = OthersMode.TUCK_AWAY) }
        val now = System.currentTimeMillis()
        rig.post(newNumber("new number", now))
        assertEquals(1, rig.box(Box.QUIET).size)
        val sender = rig.seen().single { it.displayName == "Rahul S" }
        runBlocking { rig.repository.saveContact(rig.repository.contacts.value.single().linking(sender.handles)) }
        rig.post(newNumber("did you get it", now + 60_000))
        assertEquals(listOf("did you get it"), rig.box(Box.INBOX).map { it.text })
        assertEquals(listOf("Rahul"), rig.pinged)
        assertEquals(1, rig.banners.size)
    }
}
