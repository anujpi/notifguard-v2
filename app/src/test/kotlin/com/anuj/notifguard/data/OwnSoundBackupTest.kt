package com.anuj.notifguard.data

import com.anuj.notifguard.Demo
import com.anuj.notifguard.FakeRepository
import com.anuj.notifguard.core.GuardSettings
import com.anuj.notifguard.core.PingSound
import com.anuj.notifguard.core.Tier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnSoundBackupTest {
    private val password = "correct horse".toCharArray()

    private fun saved(vararg people: com.anuj.notifguard.core.Contact) = runBlocking {
        val repository = FakeRepository()
        people.forEach { repository.saveContact(it.copy(id = 0)) }
        BackupFormat.open(BackupFormat.seal(repository.backup(), password), password).contacts
    }

    @Test fun `built-in choices go along`() {
        val (rahul, private) = saved(Demo.rahul.chose(PingSound.RISE), Demo.private.chose(PingSound.PLUCK))
        assertEquals(PingSound.RISE, rahul.heardSound)
        assertEquals(PingSound.PLUCK, private.heardSound)
    }

    @Test fun `a phone's sound or a file gives way to the phone's sound, or to silence for a private person`() {
        val (rahul, private) = saved(
            Demo.rahul.chose(PingSound.PHONE, "content://media/1", "Tone"),
            Demo.private.chose(PingSound.FILE, "abc", "Song"),
        )
        assertEquals(PingSound.DEFAULT, rahul.heardSound)
        assertNull(rahul.soundRef)
        assertNull(rahul.soundTitle)
        assertFalse(private.privateSound)
        assertEquals(PingSound.NONE, private.heardSound)
        assertNull(private.soundRef)
    }

    @Test fun `a file that has a private person picked brings them back silent`() = runBlocking {
        val repository = FakeRepository()
        repository.saveContact(Demo.private.chose(PingSound.CHIME))
        repository.bringBack(Backup(listOf(Demo.private.copy(id = 0, tier = Tier.PICKED, sound = PingSound.BELL)), GuardSettings()))
        val kept = repository.contacts.value.single()
        assertEquals(Tier.PRIVATE, kept.tier)
        assertEquals(PingSound.NONE, kept.heardSound)
        assertFalse(kept.privateSound)
        assertTrue(kept.id != 0L)
    }
}
