// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.transaction.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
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
): Boolean = isImeActive && hasExpandedState && targetValue != SheetValue.Expanded

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun FinancistoModalBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    dismissEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val isImeActive = WindowInsets.isImeVisible ||
        WindowInsets.ime.getBottom(density) > 0 ||
        WindowInsets.imeAnimationTarget.getBottom(density) > 0
    val latestIsImeActive by rememberUpdatedState(isImeActive)
    val latestDismissEnabled by rememberUpdatedState(dismissEnabled)

    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = false,
        confirmValueChange = { targetValue ->
            canConfirmSheetValueChange(
                targetValue = targetValue,
                isImeActive = latestIsImeActive,
                dismissEnabled = latestDismissEnabled,
            )
        },
    )

    LaunchedEffect(isImeActive, sheetState.hasExpandedState) {
        if (shouldAutoExpandSheet(isImeActive, sheetState.hasExpandedState, sheetState.targetValue)) {
            sheetState.expand()
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (latestDismissEnabled) onDismissRequest() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = modifier,
        content = content,
    )
}
