// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.utils

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Shared PIN hashing and verification utility.
 *
 * New PINs are encoded as salted PBKDF2-HMAC-SHA256 (`v2$<iterations>$<salt>$<hash>`), while
 * [verify] retains backward compatibility with legacy unsalted SHA-1 Base64 hashes so existing
 * users can unlock and transparently upgrade on next verification.
 */
object PinCodec {

    const val MAX_PIN_LENGTH: Int = 7

    private const val V2_PREFIX = "v2"
    private const val V2_PARTS_COUNT = 4
    private const val V2_ITERATIONS_INDEX = 1
    private const val V2_SALT_INDEX = 2
    private const val V2_HASH_INDEX = 3
    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val PBKDF2_ITERATIONS = 120_000
    private const val SALT_BYTES = 16
    private const val KEY_LENGTH_BITS = 256
    private const val LEGACY_ALGORITHM = "SHA-1"

    private val secureRandom = SecureRandom()

    @JvmStatic
    fun encode(pin: String): String {
        val salt = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(salt)
        val derived = deriveKey(pin, salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
        val encoder = Base64.getEncoder()
        return "$V2_PREFIX$$PBKDF2_ITERATIONS$${encoder.encodeToString(salt)}$${encoder.encodeToString(derived)}"
    }

    @JvmStatic
    fun encodeLegacySha1(pin: String): String {
        val digest = MessageDigest.getInstance(LEGACY_ALGORITHM)
            .digest(pin.toByteArray(StandardCharsets.UTF_8))
        return String(Base64Coder.encode(digest))
    }

    @JvmStatic
    fun verify(pin: String, storedHash: String?): Boolean {
        if (storedHash.isNullOrEmpty()) {
            return false
        }
        return if (storedHash.startsWith("$V2_PREFIX$")) {
            verifyV2(pin, storedHash)
        } else {
            val candidate = encodeLegacySha1(pin).toByteArray(StandardCharsets.UTF_8)
            val expected = storedHash.toByteArray(StandardCharsets.UTF_8)
            MessageDigest.isEqual(candidate, expected)
        }
    }

    @JvmStatic
    fun needsMigration(storedHash: String?): Boolean =
        !storedHash.isNullOrEmpty() && !storedHash.startsWith("$V2_PREFIX$")

    private fun verifyV2(pin: String, storedHash: String): Boolean {
        val parts = storedHash.split('$')
        val iterations = if (parts.size == V2_PARTS_COUNT && parts[0] == V2_PREFIX) {
            parts[V2_ITERATIONS_INDEX].toIntOrNull()?.takeIf { it > 0 }
        } else {
            null
        }
        val salt = if (iterations != null) decodeNonEmptyBase64(parts[V2_SALT_INDEX]) else null
        val expected = if (salt != null) decodeNonEmptyBase64(parts[V2_HASH_INDEX]) else null
        return if (salt != null && expected != null) {
            val derived = deriveKey(pin, salt, iterations!!, expected.size * Byte.SIZE_BITS)
            MessageDigest.isEqual(derived, expected)
        } else {
            false
        }
    }

    private fun decodeNonEmptyBase64(encoded: String): ByteArray? =
        try {
            Base64.getDecoder().decode(encoded).takeIf { it.isNotEmpty() }
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun deriveKey(
        pin: String,
        salt: ByteArray,
        iterations: Int,
        keyLengthBits: Int,
    ): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, keyLengthBits)
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
