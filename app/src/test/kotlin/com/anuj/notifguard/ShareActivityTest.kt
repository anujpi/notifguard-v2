package com.anuj.notifguard

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ShareActivityTest {
    @Test fun `with nothing to keep it leaves at once`() {
        val intent = Intent(Intent.ACTION_SEND).setClass(ApplicationProvider.getApplicationContext(), ShareActivity::class.java)
        ActivityScenario.launchActivityForResult<ShareActivity>(intent).use {
            assertTrue(it.state.isAtLeast(androidx.lifecycle.Lifecycle.State.DESTROYED))
            assertEquals(android.app.Activity.RESULT_CANCELED, it.result.resultCode)
        }
    }
}
