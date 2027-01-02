package com.anuj.notifguard

import android.content.ComponentName
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TaskAffinityTest {
    @Test
    fun `no screen of ours shares a task by affinity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        listOf(MainActivity::class.java, ShareActivity::class.java).forEach {
            val info = context.packageManager.getActivityInfo(ComponentName(context, it), 0)
            assertTrue("${it.simpleName}: ${info.taskAffinity}", info.taskAffinity.isNullOrEmpty())
        }
    }
}
