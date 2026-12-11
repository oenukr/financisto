// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.activity

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import ru.orangesoftware.financisto.R
import ru.orangesoftware.financisto.core.designsystem.theme.FinancistoTheme
import kotlin.math.roundToInt

private object PinScreenDefaults {
    const val SHAKE_STEP_MS = 45
    const val PIN_DOT_SLOT_COUNT = 4
    val SHAKE_OFFSETS_PX = listOf(-18f, 18f, -12f, 12f, -6f, 0f)
    val KEYPAD_ROWS = listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9'),
    )
}

@Composable
fun PinScreen(
    uiState: PinUiState,
    onIntent: (PinIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                when (uiState.mode) {
                    PinAuthMode.BIOMETRIC -> BiometricLockContent(
                        uiState = uiState,
                        onIntent = onIntent,
                    )
                    PinAuthMode.PIN -> PinKeypadContent(
                        uiState = uiState,
                        onIntent = onIntent,
                    )
                }
            }
        }
    }
}

@Composable
private fun PinHeader(
    icon: ImageVector,
    iconSize: Dp,
    subtitle: String,
    subtitleColor: Color,
    modifier: Modifier = Modifier,
    subtitleHeight: Dp = Dp.Unspecified,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(iconSize),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(id = R.string.pin_protection),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = subtitleColor,
            textAlign = TextAlign.Center,
            modifier = if (subtitleHeight != Dp.Unspecified) {
                Modifier.height(subtitleHeight)
            } else {
                Modifier
            },
        )
    }
}

@Composable
private fun BiometricLockContent(
    uiState: PinUiState,
    onIntent: (PinIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusMessage = resolveStatusMessage(uiState)
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PinHeader(
            icon = Icons.Filled.Fingerprint,
            iconSize = 64.dp,
            subtitle = statusMessage ?: stringResource(id = R.string.fingerprint_hint),
            subtitleColor = if (statusMessage != null) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = { onIntent(PinIntent.RetryBiometric) }) {
            Text(text = stringResource(id = R.string.pin_protection_use_fingerprint))
        }
        if (uiState.isPinFallbackAllowed) {
            Spacer(modifier = Modifier.height(12.dp))
            TextButton(onClick = { onIntent(PinIntent.SwitchToPinFallback) }) {
                Text(text = stringResource(id = R.string.use_pin))
            }
        }
    }
}

@Composable
private fun PinKeypadContent(
    uiState: PinUiState,
    onIntent: (PinIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val triggerHaptic = {
        if (uiState.isHapticFeedbackEnabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PinHeader(
            icon = Icons.Filled.Lock,
            iconSize = 48.dp,
            subtitle = resolveStatusMessage(uiState).orEmpty(),
            subtitleColor = MaterialTheme.colorScheme.error,
            subtitleHeight = 24.dp,
        )
        Spacer(modifier = Modifier.height(12.dp))
        PinDotsRow(
            pinLength = uiState.enteredPin.length,
            errorNonce = uiState.errorNonce,
            backspaceEnabled = !uiState.isVerifying,
            onBackspace = {
                triggerHaptic()
                onIntent(PinIntent.BackspacePressed)
            },
        )
        Spacer(modifier = Modifier.height(28.dp))
        PinNumberGrid(
            enabled = !uiState.isVerifying,
            isVerifying = uiState.isVerifying,
            onDigit = { digit ->
                triggerHaptic()
                onIntent(PinIntent.DigitPressed(digit))
            },
            onClear = {
                triggerHaptic()
                onIntent(PinIntent.ClearPressed)
            },
            onSubmit = {
                triggerHaptic()
                onIntent(PinIntent.SubmitPin)
            },
        )
        if (uiState.isBiometricAvailable) {
            Spacer(modifier = Modifier.height(16.dp))
            TextButton(
                onClick = { onIntent(PinIntent.RetryBiometric) },
                enabled = !uiState.isVerifying,
            ) {
                Text(text = stringResource(id = R.string.pin_protection_use_fingerprint))
            }
        }
    }
}

@Composable
private fun PinDotsRow(
    pinLength: Int,
    errorNonce: Int,
    backspaceEnabled: Boolean,
    onBackspace: () -> Unit,
) {
    val shakeOffset = remember { Animatable(0f) }
    LaunchedEffect(errorNonce) {
        if (errorNonce > 0) {
            PinScreenDefaults.SHAKE_OFFSETS_PX.forEach { target ->
                shakeOffset.animateTo(
                    target,
                    animationSpec = tween(durationMillis = PinScreenDefaults.SHAKE_STEP_MS),
                )
            }
        }
    }
    val dotCount = maxOf(PinScreenDefaults.PIN_DOT_SLOT_COUNT, pinLength)
    Row(
        modifier = Modifier
            .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(dotCount) { index ->
            val filled = index < pinLength
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(
                        if (filled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    )
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline,
                        shape = CircleShape,
                    ),
            )
        }
        IconButton(
            onClick = onBackspace,
            enabled = backspaceEnabled && pinLength > 0,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Backspace,
                contentDescription = stringResource(id = R.string.pin_delete_last_digit),
            )
        }
    }
}

@Composable
private fun PinNumberGrid(
    enabled: Boolean,
    isVerifying: Boolean,
    onDigit: (Char) -> Unit,
    onClear: () -> Unit,
    onSubmit: () -> Unit,
) {
    Column(
        modifier = Modifier.widthIn(max = 300.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PinScreenDefaults.KEYPAD_ROWS.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                row.forEach { digit ->
                    KeypadButton(
                        label = digit.toString(),
                        enabled = enabled,
                        onClick = { onDigit(digit) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KeypadButton(
                label = "C",
                enabled = enabled,
                onClick = onClear,
                modifier = Modifier.weight(1f),
            )
            KeypadButton(
                label = "0",
                enabled = enabled,
                onClick = { onDigit('0') },
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = onSubmit,
                enabled = enabled,
                modifier = Modifier
                    .weight(1f)
                    .height(60.dp),
            ) {
                if (isVerifying) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text(
                        text = stringResource(id = R.string.ok),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun KeypadButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(60.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun resolveStatusMessage(uiState: PinUiState): String? =
    uiState.statusMessageText ?: uiState.statusMessageRes?.let { stringResource(id = it) }

@Preview(showBackground = true)
@Composable
private fun PinScreenKeypadPreview() {
    FinancistoTheme {
        PinScreen(
            uiState = PinUiState(
                mode = PinAuthMode.PIN,
                enteredPin = "12",
                isBiometricAvailable = true,
            ),
            onIntent = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PinScreenBiometricPreview() {
    FinancistoTheme {
        PinScreen(
            uiState = PinUiState(
                mode = PinAuthMode.BIOMETRIC,
                isPinFallbackAllowed = true,
                isBiometricAvailable = true,
            ),
            onIntent = {},
        )
    }
}
