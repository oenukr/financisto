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
import androidx.biometric.compose.rememberAuthenticationLauncher
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
            var activeRequestUsedCrypto by remember { mutableStateOf(false) }
            val authLauncher = rememberAuthenticationLauncher(
                resultCallback = object : AuthenticationResultCallback {
                    override fun onAuthResult(result: AuthenticationResult) {
                        val cryptoVerified = if (result is AuthenticationResult.Success && activeRequestUsedCrypto) {
                            BiometricCryptoManager.verifyAuthenticatedCrypto(result.crypto)
                        } else {
                            true
                        }
                        viewModel.onIntent(PinIntent.BiometricResultReceived(result, cryptoVerified))
                    }

                    override fun onAuthAttemptFailed() {
                        viewModel.onIntent(PinIntent.BiometricAttemptFailed)
                    }
                },
            )

            LaunchedEffect(uiState.mode, uiState.biometricPromptNonce) {
                if (uiState.mode == PinAuthMode.BIOMETRIC && uiState.biometricPromptNonce > 0) {
                    val cryptoObject = if (BiometricPromptUtils.canUseStrongBiometrics(this@PinActivity)) {
                        BiometricCryptoManager.createUnlockCryptoObject()
                    } else {
                        null
                    }
                    activeRequestUsedCrypto = cryptoObject != null
                    val request = BiometricPromptUtils.createAuthenticationRequest(
                        context = this@PinActivity,
                        allowPinFallback = uiState.isPinFallbackAllowed,
                        cryptoObject = cryptoObject,
                    )
                    authLauncher.launch(request)
                }
            }

            FinancistoTheme {
                PinScreen(
                    uiState = uiState,
                    onIntent = viewModel::onIntent,
                )
            }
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
