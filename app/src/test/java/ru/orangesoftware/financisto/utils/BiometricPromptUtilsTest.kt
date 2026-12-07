// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.utils

import androidx.biometric.AuthenticationRequest
import androidx.biometric.BiometricPrompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import ru.orangesoftware.financisto.R
import javax.crypto.Cipher

@RunWith(RobolectricTestRunner::class)
class BiometricPromptUtilsTest {

    @Test
    fun createAuthenticationRequestConfiguresCustomPinFallbackWhenAllowed() {
        val context = RuntimeEnvironment.getApplication()
        val request = BiometricPromptUtils.createAuthenticationRequest(
            context = context,
            allowPinFallback = true,
            preferStrongBiometric = true,
        )

        assertEquals(context.getString(R.string.fingerprint_hint), request.title)
        assertEquals(context.getString(R.string.fingerprint_description), request.subtitle)
        assertFalse(request.isConfirmationRequired)
        assertEquals(1, request.authFallbacks.size)
        val fallback = request.authFallbacks.single()
            as AuthenticationRequest.Biometric.Fallback.CustomOption
        assertEquals(context.getString(R.string.use_pin), fallback.text)
        assertEquals(AuthenticationRequest.Biometric.Fallback.ICON_TYPE_PASSWORD, fallback.iconType)
        assertTrue(request.minStrength is AuthenticationRequest.Biometric.Strength.Class3)
        assertTrue(BiometricPromptUtils.isBiometricOnlyRequest(request))
    }

    @Test
    fun createAuthenticationRequestConfiguresDefaultCancelAndCryptoObjectWhenProvided() {
        val context = RuntimeEnvironment.getApplication()
        val cryptoObject = BiometricPrompt.CryptoObject(mock<Cipher>())
        val request = BiometricPromptUtils.createAuthenticationRequest(
            context = context,
            allowPinFallback = false,
            cryptoObject = cryptoObject,
            preferStrongBiometric = false,
        )

        assertTrue(request.authFallbacks.isEmpty())
        val strength = request.minStrength as AuthenticationRequest.Biometric.Strength.Class3
        assertSame(cryptoObject, strength.cryptoObject)
        assertTrue(BiometricPromptUtils.isBiometricOnlyRequest(request))
    }

    @Test
    fun createAuthenticationRequestUsesClass2WhenStrongNotPreferredAndNoCrypto() {
        val context = RuntimeEnvironment.getApplication()
        val request = BiometricPromptUtils.createAuthenticationRequest(
            context = context,
            allowPinFallback = true,
            cryptoObject = null,
            preferStrongBiometric = false,
        )

        assertSame(AuthenticationRequest.Biometric.Strength.Class2, request.minStrength)
    }
}
