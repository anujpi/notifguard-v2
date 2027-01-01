package com.anuj.notifguard.core

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

fun testHash(value: String): String {
    val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(ByteArray(32) { 7 }, "HmacSHA256")) }
    return mac.doFinal(value.toByteArray()).joinToString("") { "%02x".format(it) }
}
