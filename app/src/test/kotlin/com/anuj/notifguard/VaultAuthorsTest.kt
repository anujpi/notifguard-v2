package com.anuj.notifguard

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.anuj.notifguard.core.AppNames
import com.anuj.notifguard.core.Contact
import com.anuj.notifguard.core.Tier
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.StoredMessage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
class VaultAuthorsTest {
    @get:Rule val compose = createComposeRule()

    private fun said(id: Long, who: String, group: String) =
        StoredMessage(id, Box.VAULT, 1, AppNames.WHATSAPP, group, who, "words $id", id, true, "k")

    @Test fun `in a hidden group, what somebody else wrote says who`() {
        val graph = FakeGraph()
        graph.repository.contacts.value = listOf(Contact(1, "Zoya", tier = Tier.PRIVATE))
        graph.repository.stored.value = listOf(said(2, "Zed", "Trek"), said(1, "Zoya", "Hostel"))
        compose.launch(graph, FakeVault(succeeds = true))
        compose.tapLabel("Open private messages", scroll = true)
        compose.onNodeWithText("Zed in Trek", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Hostel", useUnmergedTree = true).assertExists()
    }
}
