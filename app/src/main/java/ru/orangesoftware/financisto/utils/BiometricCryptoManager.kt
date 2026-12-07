// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.utils

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricPrompt
import timber.log.Timber
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Provides hardware-backed Android Keystore [BiometricPrompt.CryptoObject] instances for Class 3
 * biometric unlock verification.
 */
object BiometricCryptoManager {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "financisto_biometric_unlock_key"
    private const val KEY_SIZE_BITS = 256
    private const val CIPHER_TRANSFORMATION =
        "${KeyProperties.KEY_ALGORITHM_AES}/${KeyProperties.BLOCK_MODE_GCM}/${KeyProperties.ENCRYPTION_PADDING_NONE}"
    private val UNLOCK_CHALLENGE = "financisto_unlock".toByteArray(StandardCharsets.UTF_8)

    fun createUnlockCryptoObject(): BiometricPrompt.CryptoObject? {
        return try {
            val cipher = initUnlockCipher(resetKey = false)
            BiometricPrompt.CryptoObject(cipher)
        } catch (e: KeyPermanentlyInvalidatedException) {
            Timber.w(e, "Biometric Keystore key permanently invalidated; regenerating")
            recreateUnlockCryptoObject()
        } catch (e: GeneralSecurityException) {
            Timber.w(e, "Unable to initialize hardware-backed biometric CryptoObject")
            null
        } catch (e: ProviderException) {
            Timber.w(e, "Android Keystore provider unavailable for biometric CryptoObject")
            null
        } catch (e: IOException) {
            Timber.w(e, "I/O error loading Android Keystore for biometric CryptoObject")
            null
        }
    }

    fun verifyAuthenticatedCrypto(cryptoObject: BiometricPrompt.CryptoObject?): Boolean {
        val cipher = cryptoObject?.cipher ?: return false
        return try {
            val ciphertext = cipher.doFinal(UNLOCK_CHALLENGE)
            ciphertext.isNotEmpty()
        } catch (e: GeneralSecurityException) {
            Timber.w(e, "Biometric CryptoObject verification failed")
            false
        } catch (e: ProviderException) {
            Timber.w(e, "Biometric CryptoObject provider failure during verification")
            false
        }
    }

    private fun recreateUnlockCryptoObject(): BiometricPrompt.CryptoObject? {
        return try {
            BiometricPrompt.CryptoObject(initUnlockCipher(resetKey = true))
        } catch (e: GeneralSecurityException) {
            Timber.w(e, "Unable to regenerate biometric Keystore key")
            null
        } catch (e: ProviderException) {
            Timber.w(e, "Keystore provider failed regenerating biometric key")
            null
        } catch (e: IOException) {
            Timber.w(e, "I/O error regenerating biometric Keystore key")
            null
        }
    }

    private fun initUnlockCipher(resetKey: Boolean): Cipher {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (resetKey && keyStore.containsAlias(KEY_ALIAS)) {
            keyStore.deleteEntry(KEY_ALIAS)
        }
        val secretKey = (keyStore.getKey(KEY_ALIAS, null) as? SecretKey) ?: generateSecretKey()
        return Cipher.getInstance(CIPHER_TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, secretKey)
        }
    }

    private fun generateSecretKey(): SecretKey {
        val builder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_SIZE_BITS)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(builder.build())
            generateKey()
        }
    }
}
