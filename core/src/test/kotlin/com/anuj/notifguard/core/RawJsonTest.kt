package com.anuj.notifguard.core

import org.junit.Assert.assertEquals
import org.junit.Test

class RawJsonTest {
    @Test
    fun `round trip`() {
        val one = Samples.waGroup().copy(people = listOf(RawPerson("A", "k", "u")), extras = mapOf("x" to "y"))
        assertEquals(one, RawJson.decode(RawJson.encode(one)))
        val many = listOf(one, Samples.igDm(), Samples.waSummary("a: b"))
        assertEquals(many, RawJson.decodeList(RawJson.encodeList(many)))
    }

    @Test
    fun `unknown keys and missing fields are tolerated`() {
        val raw = RawJson.decode("""{"key":"k","packageName":"p","fromTheFuture":{"a":1}}""")
        assertEquals(RawNotification("k", "p"), raw)
    }
}
