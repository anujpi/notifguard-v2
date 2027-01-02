package com.anuj.notifguard.service

import com.anuj.notifguard.Fake
import com.anuj.notifguard.PRIYA
import com.anuj.notifguard.RAHUL
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.ModeId
import com.anuj.notifguard.core.startFor
import com.anuj.notifguard.data.Box
import com.anuj.notifguard.data.backup
import com.anuj.notifguard.data.bringBack
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ModePipelineTest {
    private fun inExam(s: GuardSettings) = s.startFor(ModeId.EXAM, 60, System.currentTimeMillis())

    @Test
    fun `during a mode an outsider's message is kept without a sound, and the next one pings`() {
        val rig = Rig(RAHUL, settings = ::inExam)
        rig.post(Fake.dm("Rahul", "hi"))
        assertTrue(rig.pinged.isEmpty())
        assertTrue(rig.banners.isEmpty())
        assertEquals(listOf("hi"), rig.box(Box.INBOX).map { it.text })
        assertTrue("and nothing is saved as switched off", rig.repository.contacts.value.single().enabled)
    }

    @Test
    fun `a private person arrives just as ever`() {
        val rig = Rig(RAHUL, PRIYA, settings = ::inExam)
        assertTrue(rig.post(Fake.dm("Priya", "psst")))
        assertEquals(1, rig.banners.size)
        assertEquals(1, rig.pinged.size)
        assertEquals(listOf("psst"), rig.box(Box.VAULT).map { it.text })
    }

    @Test
    fun `the modes and who is in them go into the file, the one running does not`() {
        val rig = Rig(RAHUL.copy(modes = setOf(ModeId.EXAM)), settings = ::inExam)
        val file = runBlocking { rig.repository.backup() }
        assertEquals(setOf(ModeId.EXAM), file.contacts.single().modes)
        runBlocking {
            rig.repository.updateSettings { it.copy(modeRun = null, modes = emptyMap()) }
            rig.repository.bringBack(file)
        }
        assertEquals(null, rig.repository.settings.value.modeRun)
        assertEquals(file.settings.modes, rig.repository.settings.value.modes)
        assertEquals(setOf(ModeId.EXAM), rig.repository.contacts.value.single().modes)
    }
}
