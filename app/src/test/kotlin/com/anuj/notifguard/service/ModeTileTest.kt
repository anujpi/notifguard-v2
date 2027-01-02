package com.anuj.notifguard.service

import android.os.Looper
import android.service.quicksettings.Tile
import com.anuj.notifguard.GuardApp
import com.anuj.notifguard.core.ModeId
import com.anuj.notifguard.core.modeAt
import com.anuj.notifguard.core.startFor
import com.anuj.notifguard.ui.clock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(application = TestGuardApp::class, sdk = [33])
class ModeTileTest {
    private val app = RuntimeEnvironment.getApplication() as GuardApp
    private val repository get() = app.graph.repository

    private fun pass() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))

    private fun tile(): ModeTileService {
        runBlocking { repository.awaitReady() }
        val service = Robolectric.buildService(ModeTileService::class.java).create().get()
        service.onStartListening()
        pass()
        return service
    }

    @Test
    fun `a tap starts the last mode for its usual length, and another ends it`() {
        runBlocking {
            repository.awaitReady()
            repository.updateSettings { it.startFor(ModeId.EXAM, 45, 0) }
        }
        val service = tile()
        assertEquals(Tile.STATE_INACTIVE, service.qsTile.state)
        assertEquals("Exam", service.qsTile.label)
        assertNull(service.qsTile.subtitle)

        val before = System.currentTimeMillis()
        service.onClick()
        pass()
        val on = repository.settings.value.modeAt(System.currentTimeMillis())!!
        assertEquals(ModeId.EXAM, on.mode)
        assertEquals(45 * 60_000L, on.until - on.from)
        assert(on.from >= before)
        assertEquals(Tile.STATE_ACTIVE, service.qsTile.state)
        assertEquals("Until ${clock(on.until)}", service.qsTile.subtitle)

        service.onClick()
        pass()
        assertNull(repository.settings.value.modeAt(System.currentTimeMillis()))
        assertEquals(Tile.STATE_INACTIVE, service.qsTile.state)
    }
}
