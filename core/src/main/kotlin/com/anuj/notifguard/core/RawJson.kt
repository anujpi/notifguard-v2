package com.anuj.notifguard.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** The JSON the debug screen exports and the sample tests read back. */
object RawJson {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }
    private val list = ListSerializer(RawNotification.serializer())

    fun encode(raw: RawNotification): String = json.encodeToString(RawNotification.serializer(), raw)
    fun decode(text: String): RawNotification = json.decodeFromString(RawNotification.serializer(), text)
    fun encodeList(raws: List<RawNotification>): String = json.encodeToString(list, raws)
    fun decodeList(text: String): List<RawNotification> = json.decodeFromString(list, text)
}
