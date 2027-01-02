package com.anuj.notifguard

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.service.TestGuardApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestGuardApp::class, sdk = [33])
class ShareCapTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun `only the start of an endless text is taken in`() {
        val intent = Intent(Intent.ACTION_SEND).setClass(ApplicationProvider.getApplicationContext(), ShareActivity::class.java)
            .putExtra(Intent.EXTRA_TEXT, "x".repeat(200_000))
        ActivityScenario.launch<ShareActivity>(intent).use {
            val shown = SemanticsMatcher("the shared words") { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.startsWith("xx") } == true
            }
            compose.waitForIdle()
            val text = compose.onNode(shown, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsProperties.Text].single().text
            assertEquals(5_000, text.length)
        }
    }
}
