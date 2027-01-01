package com.anuj.notifguard.core

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Drop a JSON export from the debug screen into resources/samples to turn it into a test. */
class SampleReplayTest {
    private val parser = DefaultNotificationParser()

    private val files = File(javaClass.getResource("/samples")!!.toURI()).listFiles { f -> f.extension == "json" }!!
        .sortedBy { it.name }
    private val samples = files.map { it.name to RawJson.decodeSamples(it.readText()) }

    @Test
    fun `every sample parses as recorded`() {
        assertTrue(files.size >= 10)
        samples.forEach { (name, list) ->
            list.forEach { sample ->
                val parsed = parser.parse(sample.raw)
                assertEquals(name, sample.expectKind, parsed.kind.name)
                assertEquals(name, sample.expectName, parsed.conversationName)
            }
        }
    }

    @Test
    fun `every sample is decided as it should be, for the people it names`() {
        val wrong = samples.flatMap { (name, list) -> replay(name, list) }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test
    fun `every hand written sample says what a picked and an unpicked person get`() {
        samples.filter { it.second.size == 1 && it.second.single().decision == null }.forEach { (name, list) ->
            val who = list.single().cases.map { it.who }
            assertTrue("$name: $who", "picked" in who && "unpicked" in who)
        }
    }

    /** With a made-up token for every real value, each case must come out the same. */
    @Test
    fun `every sample is decided the same with its names and words replaced`() {
        val made = Pseudonyms(::testHash)
        val wrong = samples.flatMap { (name, list) ->
            val replaced = list.map { sample ->
                sample.copy(
                    cases = sample.cases.map { case ->
                        val raw = sample.raw.withPhones { case.phones[it].orEmpty() }
                        val told = made.sample(
                            raw, case.contacts, case.settings, case.replay, case.active, case.expect, case.expect.reason,
                        )
                        told.cases.single().copy(who = case.who)
                    },
                    raw = made.raw(sample.raw),
                    // The looked-up numbers travel on the person in an export.
                )
            }.mapIndexed { i, sample ->
                val original = list[i]
                sample.copy(
                    cases = sample.cases.mapIndexed { j, case ->
                        case.copy(phones = original.cases[j].phones.map { (uri, numbers) ->
                            made.raw(RawNotification("k", original.raw.packageName, people = listOf(RawPerson(uri = uri, phones = numbers))))
                                .people.single().let { it.uri!! to it.phones }
                        }.toMap())
                    },
                )
            }
            replay(name, RawJson.decodeSamples(RawJson.encodeSamples(replaced)))
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    /** A list is a stretch of one phone's day, so it goes through one engine; each case of a single sample is its own. */
    private fun replay(name: String, list: List<Sample>): List<String> {
        val shared = DefaultGuardEngine()
        return list.flatMap { sample ->
            sample.cases.mapNotNull { case ->
                val engine = if (list.size == 1) DefaultGuardEngine() else shared
                val raw = sample.raw.withPhones { case.phones[it].orEmpty() }
                    .let { if (case.phones.isEmpty()) sample.raw else it }
                val got = Expect.of(engine.decide(raw, case.contacts, case.settings, case.active, case.replay))
                if (got == case.expect) null else "$name, ${case.who}: expected ${case.expect} but got $got"
            }
        }
    }
}
