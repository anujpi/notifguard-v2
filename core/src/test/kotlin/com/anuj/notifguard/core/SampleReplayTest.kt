package com.anuj.notifguard.core

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Drop a JSON export from the debug screen into resources/samples to turn it into a test. */
class SampleReplayTest {
    private val parser = DefaultNotificationParser()

    @Test
    fun `every sample parses as recorded`() {
        val files = File(javaClass.getResource("/samples")!!.toURI()).listFiles { f -> f.extension == "json" }!!
        assertTrue(files.size >= 10)
        files.sortedBy { it.name }.forEach { file ->
            val sample = Json.parseToJsonElement(file.readText()).jsonObject
            val parsed = parser.parse(RawJson.decode(sample.getValue("raw").toString()))
            assertEquals(file.name, sample.getValue("expectKind").jsonPrimitive.content, parsed.kind.name)
            assertEquals(file.name, sample["expectName"]?.jsonPrimitive?.contentOrNull, parsed.conversationName)
        }
    }
}
