package com.anuj.notifguard

import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Handle
import com.anuj.notifguard.core.HandleType
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.StoredMessage
import com.anuj.notifguard.ui.discreet
import org.junit.Assert.assertEquals
import org.junit.Test

class DiscreetTest {
    private fun line(sender: String, group: String? = "Trek") =
        StoredMessage(0, Box.QUIET, null, "com.whatsapp", group, sender, "hi", 1, false, "k")

    private fun shown(handle: Handle, vararg messages: StoredMessage) =
        discreet(messages.toList(), listOf(Contact(id = 4, name = "Neha", tier = Tier.PRIVATE, handles = listOf(handle)))).map { it.senderName }

    @Test fun `somebody private by number only is not named however it is written`() {
        val number = Handle(null, HandleType.PHONE, "9876543210")
        assertEquals(listOf("Someone", "Someone", "Dev"), shown(number, line("+91 98765 43210"), line("\u202a+91-98765-43210\u202c"), line("Dev")))
        assertEquals(emptyList<String>(), shown(number, line("+91 98765 43210", group = null)))
    }

    @Test fun `a name is matched as it is cleaned`() {
        val handle = Handle(null, HandleType.USERNAME, "@neha_r")
        assertEquals(listOf("Someone", "Someone"), shown(handle, line("~ Neha"), line("neha_r")))
    }
}
