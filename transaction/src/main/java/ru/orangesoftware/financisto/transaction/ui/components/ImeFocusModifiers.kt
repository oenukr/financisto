// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.transaction.ui.components

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

private val DefaultBringIntoViewMargin = 12.dp

internal fun computeBringIntoViewRect(
    size: IntSize,
    extraBottomMarginPx: Float,
): Rect? = if (size.width <= 0 || size.height <= 0) {
    null
} else {
    Rect(
        left = 0f,
        top = 0f,
        right = size.width.toFloat(),
        bottom = size.height.toFloat() + extraBottomMarginPx.coerceAtLeast(0f),
    )
}

internal fun shouldRequestBringIntoView(
    isFocused: Boolean,
    currentHeightPx: Int,
    lastRequestedHeightPx: Int,
    focusJustGained: Boolean,
    imeJustSettled: Boolean,
): Boolean = isFocused &&
    currentHeightPx > 0 &&
    (focusJustGained || imeJustSettled || currentHeightPx > lastRequestedHeightPx)

internal fun shouldAutoFocusOnExpandTransition(
    previousExpanded: Boolean,
    currentExpanded: Boolean,
    isInspectionMode: Boolean,
): Boolean = !isInspectionMode && !previousExpanded && currentExpanded

internal class ImeBringIntoViewState(
    val requester: BringIntoViewRequester,
    val extraBottomMarginPx: Float,
) {
    var isFocused by mutableStateOf(false)
    var containerSize by mutableStateOf(IntSize.Zero)
}

private class ImeBringIntoViewTracker {
    var wasFocused: Boolean = false
    var wasImeSettledOpen: Boolean = false
    var lastRequestedHeightPx: Int = 0
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun rememberImeBringIntoViewState(
    extraBottomMargin: Dp = DefaultBringIntoViewMargin,
): ImeBringIntoViewState {
    val density = LocalDensity.current
    val extraBottomMarginPx = with(density) { extraBottomMargin.toPx() }
    val state = remember(extraBottomMarginPx) {
        ImeBringIntoViewState(
            requester = BringIntoViewRequester(),
            extraBottomMarginPx = extraBottomMarginPx,
        )
    }
    val tracker = remember(state) { ImeBringIntoViewTracker() }
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val imeTargetBottomPx = WindowInsets.imeAnimationTarget.getBottom(density)
    val isImeSettledOpen = imeBottomPx > 0 && imeBottomPx >= imeTargetBottomPx

    LaunchedEffect(state.isFocused, isImeSettledOpen, state.containerSize) {
        val currentHeightPx = state.containerSize.height
        if (!state.isFocused) {
            tracker.wasFocused = false
            tracker.wasImeSettledOpen = isImeSettledOpen
            tracker.lastRequestedHeightPx = currentHeightPx
        } else {
            val focusJustGained = !tracker.wasFocused
            val imeJustSettled = isImeSettledOpen && !tracker.wasImeSettledOpen
            val shouldRequest = shouldRequestBringIntoView(
                isFocused = true,
                currentHeightPx = currentHeightPx,
                lastRequestedHeightPx = tracker.lastRequestedHeightPx,
                focusJustGained = focusJustGained,
                imeJustSettled = imeJustSettled,
            )
            tracker.wasFocused = true
            tracker.wasImeSettledOpen = isImeSettledOpen
            if (shouldRequest) {
                computeBringIntoViewRect(state.containerSize, state.extraBottomMarginPx)?.let { rect ->
                    tracker.lastRequestedHeightPx = currentHeightPx
                    state.requester.bringIntoView(rect)
                }
            }
        }
    }

    return state
}

internal fun Modifier.imeBringIntoViewContainer(state: ImeBringIntoViewState): Modifier =
    bringIntoViewRequester(state.requester)
        .onSizeChanged { state.containerSize = it }

internal fun Modifier.imeBringIntoViewTrigger(
    state: ImeBringIntoViewState,
    focusRequester: FocusRequester? = null,
): Modifier {
    val base = if (focusRequester != null) focusRequester(focusRequester) else this
    return base.onFocusChanged { state.isFocused = it.isFocused }
}

@Composable
internal fun rememberAutoFocusOnExpandRequester(
    isExpanded: Boolean,
    enabled: Boolean = true,
): FocusRequester {
    val focusRequester = remember { FocusRequester() }
    val isInspectionMode = LocalInspectionMode.current
    var previousExpanded by remember { mutableStateOf(isExpanded) }

    LaunchedEffect(isExpanded, enabled, isInspectionMode) {
        val shouldFocus = enabled && shouldAutoFocusOnExpandTransition(
            previousExpanded = previousExpanded,
            currentExpanded = isExpanded,
            isInspectionMode = isInspectionMode,
        )
        previousExpanded = isExpanded
        if (shouldFocus) {
            withFrameNanos { }
            focusRequester.requestFocus()
        }
    }

    return focusRequester
}

@Composable
internal fun rememberImeDismissRunner(): (() -> Unit) -> Unit {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    return remember(focusManager, keyboardController) {
        val runner: (() -> Unit) -> Unit = { action ->
            focusManager.clearFocus()
            keyboardController?.hide()
            action()
        }
        runner
    }
}
