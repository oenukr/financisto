// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.activity

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultCallback
import androidx.biometric.AuthenticationResultLauncher
import androidx.biometric.compose.rememberAuthenticationLauncher
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.core.parameter.parametersOf
import ru.orangesoftware.financisto.core.designsystem.theme.FinancistoTheme
import ru.orangesoftware.financisto.utils.BiometricCryptoManager
import ru.orangesoftware.financisto.utils.BiometricPromptUtils
import ru.orangesoftware.financisto.utils.MyPreferences
import ru.orangesoftware.financisto.utils.PinProtection

private const val SUCCESS: String = "PIN_SUCCESS"

class PinActivity : ComponentActivity() {

    private val viewModel: PinViewModel by viewModel {
        parametersOf(buildLaunchParams())
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(MyPreferences.switchLocale(base))
    }

    override fun onStart() {
        super.onStart()
        viewModel.onActivityStarted()
    }

    override fun onStop() {
        viewModel.onActivityStopped()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        WindowCompat.enableEdgeToEdge(window)
        super.onCreate(savedInstanceState)

        onBackPressedDispatcher.addCallback(this) {
            moveTaskToBack(true)
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.effects.collect { effect ->
                    when (effect) {
                        PinEffect.UnlockSucceeded -> completeUnlock()
                    }
                }
            }
        }

        setContent {
            val uiState by viewModel.uiState
            BiometricPromptEffect(uiState = uiState)

            FinancistoTheme {
                PinScreen(
                    uiState = uiState,
                    onIntent = viewModel::onIntent,
                )
            }
        }
    }

    @Composable
    private fun BiometricPromptEffect(uiState: PinUiState) {
        var activeRequestRequiresCrypto by rememberSaveable { mutableStateOf(false) }
        var activeRequestIsBiometricOnly by rememberSaveable { mutableStateOf(true) }
        val authLauncher = rememberAuthenticationLauncher(
            resultCallback = object : AuthenticationResultCallback {
                override fun onAuthResult(result: AuthenticationResult) {
                    val cryptoVerified = if (result is AuthenticationResult.Success && activeRequestRequiresCrypto) {
                        BiometricCryptoManager.verifyAuthenticatedCrypto(result.crypto)
                    } else {
                        !activeRequestRequiresCrypto
                    }
                    viewModel.onIntent(
                        PinIntent.BiometricResultReceived(
                            result = result,
                            cryptoVerified = cryptoVerified,
                            isBiometricOnlyRequest = activeRequestIsBiometricOnly,
                        ),
                    )
                }

                override fun onAuthAttemptFailed() {
                    viewModel.onIntent(PinIntent.BiometricAttemptFailed)
                }
            },
        )

        LaunchedEffect(uiState.mode, uiState.biometricPromptNonce) {
            if (uiState.mode == PinAuthMode.BIOMETRIC && uiState.biometricPromptNonce > 0) {
                launchBiometricPrompt(
                    uiState = uiState,
                    authLauncher = authLauncher,
                    onRequestConfigured = { requiresCrypto, isBiometricOnly ->
                        activeRequestRequiresCrypto = requiresCrypto
                        activeRequestIsBiometricOnly = isBiometricOnly
                    },
                )
            }
        }
    }

    private fun launchBiometricPrompt(
        uiState: PinUiState,
        authLauncher: AuthenticationResultLauncher,
        onRequestConfigured: (requiresCrypto: Boolean, isBiometricOnly: Boolean) -> Unit,
    ) {
        if (BiometricPromptUtils.canUseStrongBiometrics(this)) {
            val cryptoObject = BiometricCryptoManager.createUnlockCryptoObject()
            if (cryptoObject == null) {
                onRequestConfigured(true, true)
                viewModel.onIntent(PinIntent.BiometricCryptoUnavailable)
                return
            }
            val request = BiometricPromptUtils.createAuthenticationRequest(
                context = this,
                allowPinFallback = uiState.isPinFallbackAllowed,
                cryptoObject = cryptoObject,
                preferStrongBiometric = true,
            )
            onRequestConfigured(true, BiometricPromptUtils.isBiometricOnlyRequest(request))
            authLauncher.launch(request)
        } else {
            val request = BiometricPromptUtils.createAuthenticationRequest(
                context = this,
                allowPinFallback = uiState.isPinFallbackAllowed,
                cryptoObject = null,
                preferStrongBiometric = false,
            )
            onRequestConfigured(false, BiometricPromptUtils.isBiometricOnlyRequest(request))
            authLauncher.launch(request)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun moveTaskToBack(nonRoot: Boolean): Boolean = super.moveTaskToBack(true)

    private fun buildLaunchParams(): PinLaunchParams = PinLaunchParams(
        hasStoredPin = !MyPreferences.getPin(this).isNullOrEmpty(),
        useBiometrics = BiometricPromptUtils.canUseBiometrics(applicationContext) &&
            MyPreferences.isPinLockUseFingerprint(this),
        isPinFallbackAllowed = MyPreferences.isUseFingerprintFallbackToPinEnabled(this),
        isHapticFeedbackEnabled = MyPreferences.isPinHapticFeedbackEnabled(this),
    )

    private fun completeUnlock() {
        PinProtection.pinUnlock(this)
        val data = Intent().putExtra(SUCCESS, true)
        setResult(RESULT_OK, data)
        finish()
    }
}
