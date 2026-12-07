// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.activity

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.appstate.transform.testing.transformTest
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.BiometricPrompt
import androidx.core.content.edit
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import ru.orangesoftware.financisto.R
import ru.orangesoftware.financisto.utils.PinCodec
import kotlin.coroutines.CoroutineContext

@RunWith(RobolectricTestRunner::class)
class PinViewModelTest {

    private fun createPrefs(storedPin: String?): SharedPreferences {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("pin_vm_test_${System.nanoTime()}", Context.MODE_PRIVATE)
        prefs.edit {
            if (storedPin == null) {
                remove("pin")
            } else {
                putString("pin", storedPin)
            }
        }
        return prefs
    }

    private fun createViewModel(
        prefs: SharedPreferences,
        useBiometrics: Boolean = false,
        isPinFallbackAllowed: Boolean = true,
        hasStoredPin: Boolean = true,
        dispatcher: CoroutineDispatcher,
        cryptoDispatcher: CoroutineDispatcher = dispatcher,
        scope: CoroutineScope,
    ): PinViewModel = PinViewModel(
        savedStateHandle = SavedStateHandle(),
        launchParams = PinLaunchParams(
            hasStoredPin = hasStoredPin,
            useBiometrics = useBiometrics,
            isPinFallbackAllowed = isPinFallbackAllowed,
            isHapticFeedbackEnabled = false,
        ),
        preferences = prefs,
        transformDispatcher = dispatcher,
        cryptoDispatcher = cryptoDispatcher,
        stateScope = scope,
    )

    @Test
    fun missingPinImmediatelyEmitsUnlockSucceeded() = transformTest {
        val prefs = createPrefs(null)
        val viewModel = createViewModel(
            prefs = prefs,
            hasStoredPin = false,
            dispatcher = testDispatcher,
            scope = backgroundScope,
        )
        advance()

        assertEquals(PinEffect.UnlockSucceeded, viewModel.effects.first())
    }

    @Test
    fun customFallbackSelectedSwitchesBiometricScreenToPinMode() = transformTest {
        val prefs = createPrefs(PinCodec.encode("1234"))
        val viewModel = createViewModel(
            prefs = prefs,
            useBiometrics = true,
            isPinFallbackAllowed = true,
            dispatcher = testDispatcher,
            scope = backgroundScope,
        )
        advance()

        assertEquals(PinAuthMode.BIOMETRIC, viewModel.uiState.value.mode)
        assertEquals(1, viewModel.uiState.value.biometricPromptNonce)

        val fallback = AuthenticationRequest.Biometric.Fallback.CustomOption(
            text = "Use PIN",
            iconType = AuthenticationRequest.Biometric.Fallback.ICON_TYPE_PASSWORD,
        )
        viewModel.onIntent(
            PinIntent.BiometricResultReceived(
                result = AuthenticationResult.CustomFallbackSelected(fallback),
                cryptoVerified = true,
            ),
        )
        advance()

        assertEquals(PinAuthMode.PIN, viewModel.uiState.value.mode)
        assertNull(viewModel.uiState.value.statusMessageRes)
        assertNull(viewModel.uiState.value.statusMessageText)
    }

    @Test
    fun biometricErrorSwitchesToPinWhenFallbackAllowedAndStaysBiometricWhenDisallowed() = transformTest {
        val prefs = createPrefs(PinCodec.encode("1234"))
        val withFallback = createViewModel(
            prefs = prefs,
            useBiometrics = true,
            isPinFallbackAllowed = true,
            dispatcher = testDispatcher,
            scope = backgroundScope,
        )
        advance()

        withFallback.onIntent(
            PinIntent.BiometricResultReceived(
                result = AuthenticationResult.Error(BiometricPrompt.ERROR_LOCKOUT, "Too many attempts"),
                cryptoVerified = false,
            ),
        )
        advance()

        assertEquals(PinAuthMode.PIN, withFallback.uiState.value.mode)
        assertEquals("Too many attempts", withFallback.uiState.value.statusMessageText)

        val withoutFallback = createViewModel(
            prefs = prefs,
            useBiometrics = true,
            isPinFallbackAllowed = false,
            dispatcher = testDispatcher,
            scope = backgroundScope,
        )
        advance()

        withoutFallback.onIntent(
            PinIntent.BiometricResultReceived(
                result = AuthenticationResult.Error(BiometricPrompt.ERROR_USER_CANCELED, "Cancelled"),
                cryptoVerified = false,
            ),
        )
        advance()

        assertEquals(PinAuthMode.BIOMETRIC, withoutFallback.uiState.value.mode)
        assertNull(withoutFallback.uiState.value.statusMessageText)

        withoutFallback.onIntent(PinIntent.RetryBiometric)
        advance()
        assertEquals(2, withoutFallback.uiState.value.biometricPromptNonce)
    }

    @Test
    fun biometricSuccessRequiresCryptoVerificationWhenCryptoUsed() = transformTest {
        val prefs = createPrefs(PinCodec.encode("1234"))
        val viewModel = createViewModel(
            prefs = prefs,
            useBiometrics = true,
            isPinFallbackAllowed = true,
            dispatcher = testDispatcher,
            scope = backgroundScope,
        )
        val emitted = mutableListOf<PinEffect>()
        val collector = backgroundScope.launch(testDispatcher) {
            viewModel.effects.collect { emitted.add(it) }
        }
        advance()

        val success = AuthenticationResult.Success(
            crypto = null,
            authType = BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC,
        )
        viewModel.onIntent(PinIntent.BiometricResultReceived(success, cryptoVerified = false))
        advance()

        assertTrue(emitted.isEmpty())
        assertEquals(PinAuthMode.PIN, viewModel.uiState.value.mode)
        assertEquals(R.string.fingerprint_error, viewModel.uiState.value.statusMessageRes)

        viewModel.onIntent(PinIntent.BiometricResultReceived(success, cryptoVerified = true))
        advance()

        assertEquals(listOf(PinEffect.UnlockSucceeded), emitted)
        collector.cancel()
    }

    @Test
    fun biometricAttemptFailedSetsStatusMessage() = transformTest {
        val prefs = createPrefs(PinCodec.encode("1234"))
        val viewModel = createViewModel(
            prefs = prefs,
            useBiometrics = true,
            dispatcher = testDispatcher,
            scope = backgroundScope,
        )
        advance()

        viewModel.onIntent(PinIntent.BiometricAttemptFailed)
        advance()

        assertEquals(R.string.fingerprint_auth_failed, viewModel.uiState.value.statusMessageRes)
    }

    @Test
    fun digitEntrySubmitWrongPinAndValidLegacyPinMigratesHash() = transformTest {
        val legacyHash = PinCodec.encodeLegacySha1("2468")
        val prefs = createPrefs(legacyHash)
        val viewModel = createViewModel(
            prefs = prefs,
            useBiometrics = false,
            dispatcher = testDispatcher,
            scope = backgroundScope,
        )
        val emitted = mutableListOf<PinEffect>()
        val collector = backgroundScope.launch(testDispatcher) {
            viewModel.effects.collect { emitted.add(it) }
        }
        advance()

        "12345678".forEach { viewModel.onIntent(PinIntent.DigitPressed(it)) }
        advance()
        assertEquals("1234567", viewModel.uiState.value.enteredPin)

        viewModel.onIntent(PinIntent.BackspacePressed)
        advance()
        assertEquals("123456", viewModel.uiState.value.enteredPin)

        viewModel.onIntent(PinIntent.SubmitPin)
        advanceUntilIdle()
        advance()
        assertEquals("", viewModel.uiState.value.enteredPin)
        assertEquals(1, viewModel.uiState.value.errorNonce)
        assertFalse(viewModel.uiState.value.isVerifying)
        assertTrue(emitted.isEmpty())

        "2468".forEach { viewModel.onIntent(PinIntent.DigitPressed(it)) }
        viewModel.onIntent(PinIntent.SubmitPin)
        advanceUntilIdle()
        advance()

        assertEquals(listOf(PinEffect.UnlockSucceeded), emitted)
        assertFalse(viewModel.uiState.value.isVerifying)
        val migrated = prefs.getString("pin", null)
        assertFalse(PinCodec.needsMigration(migrated))
        assertTrue(PinCodec.verify("2468", migrated))
        collector.cancel()
    }

    @Test
    fun submitPinSetsVerifyingGuardAndIgnoresConcurrentInput() = transformTest {
        val prefs = createPrefs(PinCodec.encode("2468"))
        val queuedCryptoTasks = ArrayDeque<Runnable>()
        val manualCryptoDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                queuedCryptoTasks.addLast(block)
            }
        }
        val viewModel = createViewModel(
            prefs = prefs,
            useBiometrics = false,
            dispatcher = testDispatcher,
            cryptoDispatcher = manualCryptoDispatcher,
            scope = backgroundScope,
        )
        val emitted = mutableListOf<PinEffect>()
        val collector = backgroundScope.launch(testDispatcher) {
            viewModel.effects.collect { emitted.add(it) }
        }
        advance()

        "2468".forEach { viewModel.onIntent(PinIntent.DigitPressed(it)) }
        viewModel.onIntent(PinIntent.SubmitPin)
        advance()

        assertTrue(viewModel.uiState.value.isVerifying)
        assertEquals(1, queuedCryptoTasks.size)

        viewModel.onIntent(PinIntent.DigitPressed('9'))
        viewModel.onIntent(PinIntent.BackspacePressed)
        viewModel.onIntent(PinIntent.ClearPressed)
        viewModel.onIntent(PinIntent.SubmitPin)
        advance()

        assertEquals("2468", viewModel.uiState.value.enteredPin)
        assertTrue(viewModel.uiState.value.isVerifying)
        assertEquals(1, queuedCryptoTasks.size)

        queuedCryptoTasks.removeFirst().run()
        advanceUntilIdle()
        advance()

        assertFalse(viewModel.uiState.value.isVerifying)
        assertEquals(listOf(PinEffect.UnlockSucceeded), emitted)
        collector.cancel()
    }

    @Test
    fun biometricCryptoUnavailableRejectsAndRespectsPinFallback() = transformTest {
        val prefs = createPrefs(PinCodec.encode("1234"))
        val withFallback = createViewModel(
            prefs = prefs,
            useBiometrics = true,
            isPinFallbackAllowed = true,
            dispatcher = testDispatcher,
            scope = backgroundScope,
        )
        val emitted = mutableListOf<PinEffect>()
        val collector = backgroundScope.launch(testDispatcher) {
            withFallback.effects.collect { emitted.add(it) }
        }
        advance()

        withFallback.onIntent(PinIntent.BiometricCryptoUnavailable)
        advance()

        assertTrue(emitted.isEmpty())
        assertEquals(PinAuthMode.PIN, withFallback.uiState.value.mode)
        assertEquals(R.string.fingerprint_error, withFallback.uiState.value.statusMessageRes)
        collector.cancel()

        val withoutFallback = createViewModel(
            prefs = prefs,
            useBiometrics = true,
            isPinFallbackAllowed = false,
            dispatcher = testDispatcher,
            scope = backgroundScope,
        )
        val noFallbackEmitted = mutableListOf<PinEffect>()
        val noFallbackCollector = backgroundScope.launch(testDispatcher) {
            withoutFallback.effects.collect { noFallbackEmitted.add(it) }
        }
        advance()

        withoutFallback.onIntent(PinIntent.BiometricCryptoUnavailable)
        advance()

        assertTrue(noFallbackEmitted.isEmpty())
        assertEquals(PinAuthMode.BIOMETRIC, withoutFallback.uiState.value.mode)
        assertEquals(R.string.fingerprint_error, withoutFallback.uiState.value.statusMessageRes)
        noFallbackCollector.cancel()
    }

    @Test
    fun api29UnknownBiometricResultRequiresCryptoAndBiometricOnlyRequest() = transformTest {
        val prefs = createPrefs(PinCodec.encode("1234"))
        val viewModel = createViewModel(
            prefs = prefs,
            useBiometrics = true,
            isPinFallbackAllowed = true,
            dispatcher = testDispatcher,
            scope = backgroundScope,
        )
        val emitted = mutableListOf<PinEffect>()
        val collector = backgroundScope.launch(testDispatcher) {
            viewModel.effects.collect { emitted.add(it) }
        }
        advance()

        val unknownSuccess = AuthenticationResult.Success(
            crypto = null,
            authType = BiometricPrompt.AUTHENTICATION_RESULT_TYPE_UNKNOWN,
        )

        viewModel.sdkIntProvider = { Build.VERSION_CODES.Q }
        viewModel.onIntent(
            PinIntent.BiometricResultReceived(
                result = unknownSuccess,
                cryptoVerified = false,
                isBiometricOnlyRequest = true,
            ),
        )
        advance()
        assertTrue(emitted.isEmpty())
        assertEquals(R.string.fingerprint_error, viewModel.uiState.value.statusMessageRes)

        viewModel.sdkIntProvider = { Build.VERSION_CODES.R }
        viewModel.onIntent(
            PinIntent.BiometricResultReceived(
                result = unknownSuccess,
                cryptoVerified = true,
                isBiometricOnlyRequest = true,
            ),
        )
        advance()
        assertTrue(emitted.isEmpty())

        viewModel.sdkIntProvider = { Build.VERSION_CODES.Q }
        viewModel.onIntent(
            PinIntent.BiometricResultReceived(
                result = unknownSuccess,
                cryptoVerified = true,
                isBiometricOnlyRequest = true,
            ),
        )
        advance()
        assertEquals(listOf(PinEffect.UnlockSucceeded), emitted)
        collector.cancel()
    }

    @Test
    fun activityStoppedDiscardsBufferedEffectsAndCancelsInFlightPinCheck() = transformTest {
        val prefs = createPrefs(PinCodec.encode("2468"))
        val queuedCryptoTasks = ArrayDeque<Runnable>()
        val manualCryptoDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                queuedCryptoTasks.addLast(block)
            }
        }
        val viewModel = createViewModel(
            prefs = prefs,
            useBiometrics = false,
            dispatcher = testDispatcher,
            cryptoDispatcher = manualCryptoDispatcher,
            scope = backgroundScope,
        )
        advance()

        "2468".forEach { viewModel.onIntent(PinIntent.DigitPressed(it)) }
        viewModel.onIntent(PinIntent.SubmitPin)
        advance()
        assertTrue(viewModel.uiState.value.isVerifying)
        assertEquals(1, queuedCryptoTasks.size)

        viewModel.onActivityStopped()
        advance()
        assertFalse(viewModel.uiState.value.isVerifying)

        queuedCryptoTasks.removeFirst().run()
        advanceUntilIdle()
        advance()

        viewModel.onActivityStarted()
        val emittedAfterRestart = mutableListOf<PinEffect>()
        val collector = backgroundScope.launch(testDispatcher) {
            viewModel.effects.collect { emittedAfterRestart.add(it) }
        }
        advance()
        assertTrue(emittedAfterRestart.isEmpty())

        val noPinPrefs = createPrefs(null)
        val noPinVm = createViewModel(
            prefs = noPinPrefs,
            hasStoredPin = false,
            dispatcher = testDispatcher,
            scope = backgroundScope,
        )
        advance()
        noPinVm.onActivityStopped()
        val noPinEmitted = mutableListOf<PinEffect>()
        val noPinCollector = backgroundScope.launch(testDispatcher) {
            noPinVm.effects.collect { noPinEmitted.add(it) }
        }
        advance()
        assertTrue(noPinEmitted.isEmpty())

        collector.cancel()
        noPinCollector.cancel()
    }
}
