package com.anuj.notifguard.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** The JSON the debug screen exports and the sample tests read back. */
object RawJson {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }
    private val list = ListSerializer(RawNotification.serializer())

    fun encode(raw: RawNotification): String = json.encodeToString(RawNotification.serializer(), raw)

    /** With what the app did with it and how long each step took on top; [decode] leaves that out. */
    fun encode(raw: RawNotification, reason: String): String = json.encodeToString(JsonObject.serializer(), told(raw, reason))
    fun encodeTold(entries: List<Pair<RawNotification, String>>): String =
        json.encodeToString(ListSerializer(JsonObject.serializer()), entries.map { (raw, reason) -> told(raw, reason) })

    private fun told(raw: RawNotification, reason: String): JsonObject {
        val parts = reason.split(". ").filter { it.isNotEmpty() }
        return buildJsonObject {
            put("decision", parts.firstOrNull().orEmpty())
            put("steps", JsonArray(parts.drop(1).map(::JsonPrimitive)))
            json.encodeToJsonElement(RawNotification.serializer(), raw).jsonObject.forEach { (key, value) -> put(key, value) }
        }
    }
    private val samples = ListSerializer(Sample.serializer())

    fun encodeSamples(entries: List<Sample>): String = json.encodeToString(samples, entries)

    /** A sample file holds one sample, or an export's list of them in the order they happened. */
    fun decodeSamples(text: String): List<Sample> =
        if (text.trimStart().startsWith("[")) json.decodeFromString(samples, text)
        else listOf(json.decodeFromString(Sample.serializer(), text))

    fun decode(text: String): RawNotification = json.decodeFromString(RawNotification.serializer(), text)
    fun encodeList(raws: List<RawNotification>): String = json.encodeToString(list, raws)
    fun decodeList(text: String): List<RawNotification> = json.decodeFromString(list, text)
}
