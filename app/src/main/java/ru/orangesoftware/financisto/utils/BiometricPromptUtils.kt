// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.utils

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultCallback
import androidx.biometric.AuthenticationResultLauncher
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.biometric.registerForAuthenticationResult
import ru.orangesoftware.financisto.R

object BiometricPromptUtils {

    private const val AUTHENTICATORS_ANY_BIOMETRIC =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK

    fun createAuthenticationRequest(
        context: Context,
        allowPinFallback: Boolean,
        cryptoObject: BiometricPrompt.CryptoObject? = null,
        preferStrongBiometric: Boolean = canUseStrongBiometrics(context),
    ): AuthenticationRequest.Biometric {
        val title = context.getString(R.string.fingerprint_hint)
        val builder = if (allowPinFallback) {
            AuthenticationRequest.Biometric.Builder(
                title,
                AuthenticationRequest.Biometric.Fallback.CustomOption(
                    text = context.getString(R.string.use_pin),
                    iconType = AuthenticationRequest.Biometric.Fallback.ICON_TYPE_PASSWORD,
                ),
            )
        } else {
            AuthenticationRequest.Biometric.Builder(title)
        }
        val minStrength = when {
            cryptoObject != null -> AuthenticationRequest.Biometric.Strength.Class3(cryptoObject)
            preferStrongBiometric -> AuthenticationRequest.Biometric.Strength.Class3()
            else -> AuthenticationRequest.Biometric.Strength.Class2
        }
        return builder
            .setSubtitle(context.getString(R.string.fingerprint_description))
            .setMinStrength(minStrength)
            .setIsConfirmationRequired(false)
            .build()
    }

    fun ComponentActivity.registerBiometricAuthLauncher(
        onResult: (AuthenticationResult) -> Unit,
        onAttemptFailed: () -> Unit = {},
    ): AuthenticationResultLauncher = registerForAuthenticationResult(
        object : AuthenticationResultCallback {
            override fun onAuthResult(result: AuthenticationResult) {
                onResult(result)
            }

            override fun onAuthAttemptFailed() {
                onAttemptFailed()
            }
        },
    )

    fun isBiometricOnlyRequest(request: AuthenticationRequest.Biometric): Boolean =
        request.authFallbacks.none { it is AuthenticationRequest.Biometric.Fallback.DeviceCredential }

    fun canUseBiometrics(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(AUTHENTICATORS_ANY_BIOMETRIC) ==
            BiometricManager.BIOMETRIC_SUCCESS

    fun canUseStrongBiometrics(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS

    fun reasonFingerprintUnavailable(context: Context): String =
        when (BiometricManager.from(context).canAuthenticate(AUTHENTICATORS_ANY_BIOMETRIC)) {
            BiometricManager.BIOMETRIC_SUCCESS -> "Success"
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            -> context.getString(R.string.fingerprint_unavailable_hardware)
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                context.getString(R.string.fingerprint_unavailable_enrolled_fingerprints)
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
                context.getString(R.string.fingerprint_security_update_required)
            BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED,
            BiometricManager.BIOMETRIC_STATUS_UNKNOWN,
            -> context.getString(R.string.fingerprint_unavailable_unknown)
            else -> context.getString(R.string.fingerprint_unavailable_unknown)
        }
}
