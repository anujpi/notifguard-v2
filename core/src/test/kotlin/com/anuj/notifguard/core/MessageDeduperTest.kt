package com.anuj.notifguard.core

import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageDeduperTest {
    @Test
    fun `second sighting is not new`() {
        val deduper = MessageDeduper()
        assertTrue(deduper.isNew("a"))
        assertFalse(deduper.isNew("a"))
    }

    @Test
    fun `oldest unused id is evicted first`() {
        val deduper = MessageDeduper(capacity = 2)
        deduper.isNew("a")
        deduper.isNew("b")
        deduper.isNew("a")
        deduper.isNew("c")
        assertFalse(deduper.isNew("a"))
        assertTrue(deduper.isNew("b"))
    }

    @Test
    fun `expiry counts from the last sighting`() {
        val deduper = MessageDeduper()
        assertTrue(deduper.isNew("a", now = 0, expiry = 10))
        assertFalse(deduper.isNew("a", now = 8, expiry = 10))
        assertFalse(deduper.isNew("a", now = 16, expiry = 10))
        assertTrue(deduper.isNew("a", now = 30, expiry = 10))
    }

    @Test
    fun `concurrent callers see each id as new once`() {
        val deduper = MessageDeduper()
        val fresh = AtomicInteger()
        List(8) { thread { repeat(500) { if (deduper.isNew("id$it")) fresh.incrementAndGet() } } }.forEach { it.join() }
        assertEquals(500, fresh.get())
    }
}
