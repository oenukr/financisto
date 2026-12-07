// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.transaction.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity

@OptIn(ExperimentalMaterial3Api::class)
internal fun canConfirmSheetValueChange(
    targetValue: SheetValue,
    isImeActive: Boolean,
    dismissEnabled: Boolean,
): Boolean = when (targetValue) {
    SheetValue.Hidden -> dismissEnabled
    SheetValue.PartiallyExpanded -> !isImeActive
    SheetValue.Expanded -> true
}

@OptIn(ExperimentalMaterial3Api::class)
internal fun shouldAutoExpandSheet(
    isImeActive: Boolean,
    hasExpandedState: Boolean,
    targetValue: SheetValue,
): Boolean = isImeActive &&
    hasExpandedState &&
    targetValue != SheetValue.Expanded &&
    targetValue != SheetValue.Hidden

internal fun shouldFillSheetHeight(
    expandToFillHeightWhenImeActive: Boolean,
    hasExpandedForIme: Boolean,
): Boolean = expandToFillHeightWhenImeActive && hasExpandedForIme

private class SheetImeState {
    var isImeActive: Boolean = false
    var hasExpandedForIme by mutableStateOf(false)
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun FinancistoModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    dismissEnabled: Boolean = true,
    expandToFillHeightWhenImeActive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val latestDismissEnabled by rememberUpdatedState(dismissEnabled)
    val imeState = remember { SheetImeState() }

    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = false,
        confirmValueChange = { targetValue ->
            canConfirmSheetValueChange(
                targetValue = targetValue,
                isImeActive = imeState.isImeActive,
                dismissEnabled = latestDismissEnabled,
            )
        },
    )

    ModalBottomSheet(
        onDismissRequest = { if (latestDismissEnabled) onDismissRequest() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = modifier,
    ) {
        val density = LocalDensity.current
        val isImeActive = WindowInsets.isImeVisible ||
            WindowInsets.ime.getBottom(density) > 0 ||
            WindowInsets.imeAnimationTarget.getBottom(density) > 0
        SideEffect {
            imeState.isImeActive = isImeActive
        }
        LaunchedEffect(isImeActive) {
            if (isImeActive) {
                imeState.hasExpandedForIme = true
            }
        }
        LaunchedEffect(isImeActive, sheetState.hasExpandedState, sheetState.targetValue) {
            if (shouldAutoExpandSheet(isImeActive, sheetState.hasExpandedState, sheetState.targetValue)) {
                sheetState.expand()
            }
        }

        val fillModifier = if (shouldFillSheetHeight(expandToFillHeightWhenImeActive, imeState.hasExpandedForIme)) {
            Modifier.fillMaxHeight()
        } else {
            Modifier
        }
        Column(modifier = Modifier.fillMaxWidth().then(fillModifier)) {
            content()
        }
    }
}
