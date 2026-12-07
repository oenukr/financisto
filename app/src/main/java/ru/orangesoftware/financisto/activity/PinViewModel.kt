// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.activity

import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import androidx.annotation.StringRes
import androidx.annotation.VisibleForTesting
import androidx.appstate.transform.transform
import androidx.biometric.AuthenticationResult
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.core.content.edit
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.savedstate.SavedStateContainer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.orangesoftware.financisto.R
import ru.orangesoftware.financisto.utils.PinCodec
import timber.log.Timber

data class PinLaunchParams(
    val hasStoredPin: Boolean,
    val useBiometrics: Boolean,
    val isPinFallbackAllowed: Boolean,
    val isHapticFeedbackEnabled: Boolean,
)

enum class PinAuthMode {
    BIOMETRIC,
    PIN,
}

data class PinUiState(
    val mode: PinAuthMode = PinAuthMode.PIN,
    val enteredPin: String = "",
    val maxPinLength: Int = PinCodec.MAX_PIN_LENGTH,
    val isPinFallbackAllowed: Boolean = true,
    val isBiometricAvailable: Boolean = false,
    val isHapticFeedbackEnabled: Boolean = true,
    val isVerifying: Boolean = false,
    val biometricPromptNonce: Int = 0,
    val errorNonce: Int = 0,
    @param:StringRes val statusMessageRes: Int? = null,
    val statusMessageText: String? = null,
)

sealed interface PinEffect {
    data object UnlockSucceeded : PinEffect
}

sealed interface PinIntent {
    data class DigitPressed(val digit: Char) : PinIntent
    data object BackspacePressed : PinIntent
    data object ClearPressed : PinIntent
    data object SubmitPin : PinIntent
    data object RetryBiometric : PinIntent
    data object SwitchToPinFallback : PinIntent
    data class BiometricResultReceived(
        val result: AuthenticationResult,
        val cryptoVerified: Boolean,
        val isBiometricOnlyRequest: Boolean = true,
    ) : PinIntent
    data object BiometricCryptoUnavailable : PinIntent
    data object BiometricAttemptFailed : PinIntent
}

@Suppress("InjectDispatcher", "TooManyFunctions")
class PinViewModel(
    savedStateHandle: SavedStateHandle,
    private val launchParams: PinLaunchParams,
    private val preferences: SharedPreferences,
    transformDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val cryptoDispatcher: CoroutineDispatcher = Dispatchers.Default,
    stateScope: CoroutineScope? = null,
) : ViewModel() {

    private val scope: CoroutineScope = stateScope ?: viewModelScope
    private val initialMode = if (launchParams.useBiometrics) PinAuthMode.BIOMETRIC else PinAuthMode.PIN

    private val modeAtom = mutableStateOf(initialMode)
    private val enteredPinAtom = mutableStateOf("")
    private val isVerifyingAtom = mutableStateOf(false)
    private val biometricPromptNonceAtom = mutableIntStateOf(if (launchParams.useBiometrics) 1 else 0)
    private val errorNonceAtom = mutableIntStateOf(0)
    private val statusMessageResAtom = mutableStateOf<Int?>(null)
    private val statusMessageTextAtom = mutableStateOf<String?>(null)
    private var verifyJob: Job? = null
    private var isActivityStarted: Boolean = true

    @VisibleForTesting
    internal var sdkIntProvider: () -> Int = { Build.VERSION.SDK_INT }

    private val container = SavedStateContainer().apply {
        savedStateHandle.get<Bundle>(KEY_TRANSFORM_CONTAINER)?.let(::restoreState)
        savedStateHandle.setSavedStateProvider(KEY_TRANSFORM_CONTAINER) { saveState() }
    }

    val uiState: State<PinUiState> = transform(
        initialValue = PinUiState(
            mode = initialMode,
            maxPinLength = PinCodec.MAX_PIN_LENGTH,
            isPinFallbackAllowed = launchParams.isPinFallbackAllowed,
            isBiometricAvailable = launchParams.useBiometrics,
            isHapticFeedbackEnabled = launchParams.isHapticFeedbackEnabled,
            isVerifying = isVerifyingAtom.value,
            biometricPromptNonce = biometricPromptNonceAtom.intValue,
        ),
        scope = scope,
        container = container,
        dispatcher = transformDispatcher,
    ) {
        PinUiState(
            mode = modeAtom.value,
            enteredPin = enteredPinAtom.value,
            maxPinLength = PinCodec.MAX_PIN_LENGTH,
            isPinFallbackAllowed = launchParams.isPinFallbackAllowed,
            isBiometricAvailable = launchParams.useBiometrics,
            isHapticFeedbackEnabled = launchParams.isHapticFeedbackEnabled,
            isVerifying = isVerifyingAtom.value,
            biometricPromptNonce = biometricPromptNonceAtom.intValue,
            errorNonce = errorNonceAtom.intValue,
            statusMessageRes = statusMessageResAtom.value,
            statusMessageText = statusMessageTextAtom.value,
        )
    }

    private val _effects = Channel<PinEffect>(Channel.BUFFERED)
    val effects: Flow<PinEffect> = _effects.receiveAsFlow()

    init {
        if (!launchParams.hasStoredPin || preferences.getString(KEY_PIN, null).isNullOrEmpty()) {
            emitUnlockSucceeded()
        }
    }

    fun onActivityStarted() {
        if (!isActivityStarted) {
            isActivityStarted = true
            if (!launchParams.hasStoredPin || preferences.getString(KEY_PIN, null).isNullOrEmpty()) {
                emitUnlockSucceeded()
            }
        }
    }

    fun onActivityStopped() {
        isActivityStarted = false
        verifyJob?.cancel()
        verifyJob = null
        Snapshot.withMutableSnapshot {
            isVerifyingAtom.value = false
        }
        while (_effects.tryReceive().isSuccess) {
            // Discard pending unlock effects when activity stops so returning after lock expiry cannot unlock.
        }
    }

    private fun emitUnlockSucceeded() {
        if (!isActivityStarted) return
        _effects.trySend(PinEffect.UnlockSucceeded)
    }

    fun onIntent(intent: PinIntent) {
        when (intent) {
            is PinIntent.DigitPressed -> handleDigitPressed(intent.digit)
            PinIntent.BackspacePressed -> handleBackspacePressed()
            PinIntent.ClearPressed -> handleClearPressed()
            PinIntent.SubmitPin -> handleSubmitPin()
            PinIntent.RetryBiometric -> handleRetryBiometric()
            PinIntent.SwitchToPinFallback -> handleSwitchToPinFallback()
            is PinIntent.BiometricResultReceived -> handleBiometricResult(
                result = intent.result,
                cryptoVerified = intent.cryptoVerified,
                isBiometricOnlyRequest = intent.isBiometricOnlyRequest,
            )
            PinIntent.BiometricCryptoUnavailable -> handleBiometricCryptoUnavailable()
            PinIntent.BiometricAttemptFailed -> handleBiometricAttemptFailed()
        }
    }

    private fun handleDigitPressed(digit: Char) {
        if (!digit.isDigit() || isVerifyingAtom.value) return
        Snapshot.withMutableSnapshot {
            if (enteredPinAtom.value.length < PinCodec.MAX_PIN_LENGTH) {
                enteredPinAtom.value += digit
                statusMessageResAtom.value = null
                statusMessageTextAtom.value = null
            }
        }
    }

    private fun handleBackspacePressed() {
        if (isVerifyingAtom.value) return
        Snapshot.withMutableSnapshot {
            val current = enteredPinAtom.value
            if (current.isNotEmpty()) {
                enteredPinAtom.value = current.dropLast(1)
            }
        }
    }

    private fun handleClearPressed() {
        if (isVerifyingAtom.value) return
        Snapshot.withMutableSnapshot {
            enteredPinAtom.value = ""
            statusMessageResAtom.value = null
            statusMessageTextAtom.value = null
        }
    }

    private fun handleSubmitPin() {
        if (isVerifyingAtom.value) return
        val storedPin = preferences.getString(KEY_PIN, null)
        if (storedPin.isNullOrEmpty()) {
            emitUnlockSucceeded()
            return
        }
        val candidate = enteredPinAtom.value
        Snapshot.withMutableSnapshot {
            isVerifyingAtom.value = true
            statusMessageResAtom.value = null
            statusMessageTextAtom.value = null
        }
        verifyJob = scope.launch {
            val outcome = withContext(cryptoDispatcher) {
                val isValid = PinCodec.verify(candidate, storedPin)
                val upgradedHash = if (isValid && PinCodec.needsMigration(storedPin)) {
                    PinCodec.encode(candidate)
                } else {
                    null
                }
                isValid to upgradedHash
            }
            applyPinVerificationOutcome(isValid = outcome.first, upgradedHash = outcome.second)
        }
    }

    private fun applyPinVerificationOutcome(
        isValid: Boolean,
        upgradedHash: String?,
    ) {
        if (isValid) {
            if (upgradedHash != null) {
                preferences.edit { putString(KEY_PIN, upgradedHash) }
            }
            Snapshot.withMutableSnapshot {
                isVerifyingAtom.value = false
            }
            emitUnlockSucceeded()
        } else {
            Snapshot.withMutableSnapshot {
                isVerifyingAtom.value = false
                enteredPinAtom.value = ""
                errorNonceAtom.intValue += 1
                statusMessageResAtom.value = null
                statusMessageTextAtom.value = null
            }
        }
    }

    private fun handleRetryBiometric() {
        if (!launchParams.useBiometrics) return
        Snapshot.withMutableSnapshot {
            modeAtom.value = PinAuthMode.BIOMETRIC
            statusMessageResAtom.value = null
            statusMessageTextAtom.value = null
            biometricPromptNonceAtom.intValue += 1
        }
    }

    private fun handleSwitchToPinFallback() {
        if (!launchParams.isPinFallbackAllowed) return
        Snapshot.withMutableSnapshot {
            modeAtom.value = PinAuthMode.PIN
            statusMessageResAtom.value = null
            statusMessageTextAtom.value = null
        }
    }

    private fun handleBiometricAttemptFailed() {
        Timber.d("User biometric attempt rejected")
        Snapshot.withMutableSnapshot {
            statusMessageResAtom.value = R.string.fingerprint_auth_failed
            statusMessageTextAtom.value = null
        }
    }

    private fun handleBiometricResult(
        result: AuthenticationResult,
        cryptoVerified: Boolean,
        isBiometricOnlyRequest: Boolean,
    ) {
        when (result) {
            is AuthenticationResult.Success -> handleBiometricSuccess(
                result = result,
                cryptoVerified = cryptoVerified,
                isBiometricOnlyRequest = isBiometricOnlyRequest,
            )
            is AuthenticationResult.CustomFallbackSelected -> {
                Timber.d("Biometric custom fallback selected: %s", result.fallback.text)
                Snapshot.withMutableSnapshot {
                    modeAtom.value = PinAuthMode.PIN
                    statusMessageResAtom.value = null
                    statusMessageTextAtom.value = null
                }
            }
            is AuthenticationResult.Error -> handleBiometricError(result)
        }
    }

    private fun handleBiometricCryptoUnavailable() {
        Timber.w("Strong biometric CryptoObject unavailable; rejecting biometric unlock")
        Snapshot.withMutableSnapshot {
            if (launchParams.isPinFallbackAllowed) {
                modeAtom.value = PinAuthMode.PIN
            }
            statusMessageResAtom.value = R.string.fingerprint_error
            statusMessageTextAtom.value = null
        }
    }

    private fun handleBiometricSuccess(
        result: AuthenticationResult.Success,
        cryptoVerified: Boolean,
        isBiometricOnlyRequest: Boolean,
    ) {
        val validType = when (result.authType) {
            BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC -> true
            BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL -> !isBiometricOnlyRequest
            BiometricPrompt.AUTHENTICATION_RESULT_TYPE_UNKNOWN ->
                isBiometricOnlyRequest && sdkIntProvider() == Build.VERSION_CODES.Q
            else -> false
        }
        if (validType && cryptoVerified) {
            Timber.d("Biometric authentication succeeded (authType=%d)", result.authType)
            verifyJob?.cancel()
            verifyJob = null
            Snapshot.withMutableSnapshot {
                isVerifyingAtom.value = false
            }
            emitUnlockSucceeded()
            return
        }
        Timber.w(
            "Biometric auth rejected (authType=%d, validType=%b, cryptoVerified=%b)",
            result.authType,
            validType,
            cryptoVerified,
        )
        Snapshot.withMutableSnapshot {
            if (launchParams.isPinFallbackAllowed) {
                modeAtom.value = PinAuthMode.PIN
            }
            statusMessageResAtom.value = R.string.fingerprint_error
            statusMessageTextAtom.value = null
        }
    }

    private fun handleBiometricError(error: AuthenticationResult.Error) {
        Timber.d("Biometric error %d: %s", error.errorCode, error.errString)
        val rawErrorText = error.errString.toString().takeIf { it.isNotBlank() }
        val isUserCancel = error.errorCode in USER_CANCEL_ERROR_CODES
        Snapshot.withMutableSnapshot {
            if (launchParams.isPinFallbackAllowed) {
                modeAtom.value = PinAuthMode.PIN
                if (isUserCancel) {
                    statusMessageResAtom.value = null
                    statusMessageTextAtom.value = null
                } else {
                    statusMessageTextAtom.value = rawErrorText
                    statusMessageResAtom.value = if (rawErrorText == null) R.string.fingerprint_error else null
                }
            } else {
                modeAtom.value = PinAuthMode.BIOMETRIC
                statusMessageTextAtom.value = if (isUserCancel) null else rawErrorText
                statusMessageResAtom.value = if (!isUserCancel && rawErrorText == null) {
                    R.string.fingerprint_error
                } else {
                    null
                }
            }
        }
    }

    companion object {
        internal const val KEY_TRANSFORM_CONTAINER = "pin_transform_container"
        private const val KEY_PIN = "pin"
        private val USER_CANCEL_ERROR_CODES = setOf(
            BiometricPrompt.ERROR_CANCELED,
            BiometricPrompt.ERROR_USER_CANCELED,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
        )
    }
}
