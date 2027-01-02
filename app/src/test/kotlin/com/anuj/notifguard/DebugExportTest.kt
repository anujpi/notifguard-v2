package com.anuj.notifguard

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.anuj.notifguard.ui.screens.dropExports
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DebugExportTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dir = File(context.cacheDir, "debug")

    private fun export(name: String, minutesOld: Int) = File(dir, name).apply {
        dir.mkdirs()
        writeText("{}")
        setLastModified(System.currentTimeMillis() - minutesOld * 60_000L)
    }

    @Test fun `an export an hour old goes, a newer one stays`() {
        export("old.json", 61)
        export("new.json", 5)
        dropExports(context, 60 * 60_000L)
        assertEquals(listOf("new.json"), dir.list()!!.toList())
    }

    @Test fun `none is left over from before a start`() {
        val left = export("raku-samples.json", 5)
        RealAppGraph(context, FakeCrypto())
        assertFalse(left.exists())
    }
}
