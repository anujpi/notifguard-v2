package com.anuj.notifguard.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

interface Crypto {
    /** False while the key can't be fetched, which may pass; true says nothing about old rows. */
    fun available(): Boolean

    fun encrypt(plain: String): ByteArray

    /** Null when the bytes cannot be read back (lost key, damaged row). */
    fun decrypt(data: ByteArray): String?

    /** Stable keyed hash, so duplicates can be found without storing what they say. */
    fun fingerprint(value: String): String
}

private const val TRANSFORM = "AES/GCM/NoPadding"
private const val IV_BYTES = 12

/** AES-GCM with the random IV stored in front of the ciphertext. */
private fun seal(key: SecretKey, plain: ByteArray): ByteArray {
    val cipher = Cipher.getInstance(TRANSFORM)
    cipher.init(Cipher.ENCRYPT_MODE, key)
    return cipher.iv + cipher.doFinal(plain)
}

private fun unseal(key: SecretKey, data: ByteArray): ByteArray {
    val cipher = Cipher.getInstance(TRANSFORM)
    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data, 0, IV_BYTES))
    return cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)
}

/** [keyBytes] returns the 256-bit data key, or null if it is unavailable right now. */
open class AesCrypto(private val keyBytes: () -> ByteArray?) : Crypto {
    private class Keys(val cipher: SecretKey, val mac: SecretKey)

    @Volatile private var cached: Keys? = null

    private fun keys(): Keys? = cached ?: synchronized(this) {
        cached ?: keyBytes()?.let { bytes ->
            val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(bytes, "HmacSHA256")) }
            Keys(SecretKeySpec(bytes, "AES"), SecretKeySpec(mac.doFinal("fingerprint".toByteArray()), "HmacSHA256"))
                .also { cached = it }
        }
    }

    private fun requireKeys() = checkNotNull(keys()) { "Encryption key unavailable" }

    override fun available() = keys() != null

    override fun encrypt(plain: String): ByteArray = seal(requireKeys().cipher, plain.toByteArray())

    override fun decrypt(data: ByteArray): String? =
        runCatching { keys()?.let { String(unseal(it.cipher, data)) } }.getOrNull()

    override fun fingerprint(value: String): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(requireKeys().mac) }
        return mac.doFinal(value.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

/**
 * The data key is random, and stored wrapped by an AndroidKeyStore AES-256-GCM key. The Keystore is
 * used once per process: per-row Keystore calls take milliseconds each and a full inbox has thousands.
 * No user authentication, because the listener must write while the phone is locked.
 */
class KeystoreCrypto(context: Context) : AesCrypto(wrappedKey(context.applicationContext))

private const val ALIAS = "notifguard"
private const val PREFS = "notifguard_key"
private const val WRAPPED = "wrapped"

private fun wrappedKey(context: Context): () -> ByteArray? = {
    // Keystore calls fail now and then on some phones, so try again before giving up.
    (1..3).firstNotNullOfOrNull {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val master = store.getKey(ALIAS, null) as SecretKey?
            val saved = prefs.getString(WRAPPED, null)
            // Replacing the key loses everything stored, so only do it when the Keystore's is truly gone.
            check(master != null || !store.containsAlias(ALIAS)) { "Keystore key exists but cannot be read" }
            if (master != null && saved != null) {
                unseal(master, Base64.decode(saved, Base64.NO_WRAP))
            } else {
                // First run, or the Keystore was wiped and the old data is unreadable anyway.
                val data = ByteArray(32).also(SecureRandom()::nextBytes)
                val wrapped = Base64.encodeToString(seal(master ?: newMasterKey(), data), Base64.NO_WRAP)
                check(prefs.edit().putString(WRAPPED, wrapped).commit())
                data
            }
        }.getOrNull()
    }
}

private fun newMasterKey(): SecretKey =
    KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
        init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        generateKey()
    }
