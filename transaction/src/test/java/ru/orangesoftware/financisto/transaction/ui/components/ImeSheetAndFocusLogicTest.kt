// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.transaction.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalMaterial3Api::class)
class ImeSheetAndFocusLogicTest {

    @Test
    fun canConfirmSheetValueChangeBlocksPartiallyExpandedOnlyWhenImeIsActive() {
        assertFalse(
            canConfirmSheetValueChange(
                targetValue = SheetValue.PartiallyExpanded,
                isImeActive = true,
                dismissEnabled = true,
            ),
        )
        assertTrue(
            canConfirmSheetValueChange(
                targetValue = SheetValue.PartiallyExpanded,
                isImeActive = false,
                dismissEnabled = true,
            ),
        )
        assertTrue(
            canConfirmSheetValueChange(
                targetValue = SheetValue.Expanded,
                isImeActive = true,
                dismissEnabled = true,
            ),
        )
        assertTrue(
            canConfirmSheetValueChange(
                targetValue = SheetValue.Expanded,
                isImeActive = false,
                dismissEnabled = false,
            ),
        )
    }

    @Test
    fun canConfirmSheetValueChangeRespectsDismissEnabledForHiddenState() {
        assertTrue(
            canConfirmSheetValueChange(
                targetValue = SheetValue.Hidden,
                isImeActive = true,
                dismissEnabled = true,
            ),
        )
        assertFalse(
            canConfirmSheetValueChange(
                targetValue = SheetValue.Hidden,
                isImeActive = true,
                dismissEnabled = false,
            ),
        )
        assertFalse(
            canConfirmSheetValueChange(
                targetValue = SheetValue.Hidden,
                isImeActive = false,
                dismissEnabled = false,
            ),
        )
    }

    @Test
    fun shouldAutoExpandSheetExpandsOnlyWhenImeActiveAndNotAlreadyExpanded() {
        assertTrue(
            shouldAutoExpandSheet(
                isImeActive = true,
                hasExpandedState = true,
                targetValue = SheetValue.PartiallyExpanded,
            ),
        )
        assertTrue(
            shouldAutoExpandSheet(
                isImeActive = true,
                hasExpandedState = true,
                targetValue = SheetValue.Hidden,
            ),
        )
        assertFalse(
            shouldAutoExpandSheet(
                isImeActive = true,
                hasExpandedState = true,
                targetValue = SheetValue.Expanded,
            ),
        )
        assertFalse(
            shouldAutoExpandSheet(
                isImeActive = true,
                hasExpandedState = false,
                targetValue = SheetValue.PartiallyExpanded,
            ),
        )
        assertFalse(
            shouldAutoExpandSheet(
                isImeActive = false,
                hasExpandedState = true,
                targetValue = SheetValue.Expanded,
            ),
        )
    }

    @Test
    fun computeBringIntoViewRectHandlesZeroSizeAndAddsBottomMargin() {
        assertNull(computeBringIntoViewRect(IntSize(0, 100), 24f))
        assertNull(computeBringIntoViewRect(IntSize(100, 0), 24f))
        assertNull(computeBringIntoViewRect(IntSize(-1, 100), 24f))

        assertEquals(
            Rect(left = 0f, top = 0f, right = 400f, bottom = 224f),
            computeBringIntoViewRect(IntSize(400, 200), 24f),
        )
        assertEquals(
            Rect(left = 0f, top = 0f, right = 400f, bottom = 200f),
            computeBringIntoViewRect(IntSize(400, 200), -10f),
        )
    }

    @Test
    fun shouldRequestBringIntoViewReactsToFocusImeSettleAndContainerExpansion() {
        assertFalse(
            shouldRequestBringIntoView(
                isFocused = false,
                currentHeightPx = 200,
                lastRequestedHeightPx = 100,
                focusJustGained = true,
                imeJustSettled = true,
            ),
        )
        assertFalse(
            shouldRequestBringIntoView(
                isFocused = true,
                currentHeightPx = 0,
                lastRequestedHeightPx = 0,
                focusJustGained = true,
                imeJustSettled = true,
            ),
        )
        assertTrue(
            shouldRequestBringIntoView(
                isFocused = true,
                currentHeightPx = 120,
                lastRequestedHeightPx = 120,
                focusJustGained = true,
                imeJustSettled = false,
            ),
        )
        assertTrue(
            shouldRequestBringIntoView(
                isFocused = true,
                currentHeightPx = 120,
                lastRequestedHeightPx = 120,
                focusJustGained = false,
                imeJustSettled = true,
            ),
        )
        assertTrue(
            shouldRequestBringIntoView(
                isFocused = true,
                currentHeightPx = 320,
                lastRequestedHeightPx = 120,
                focusJustGained = false,
                imeJustSettled = false,
            ),
        )
        assertFalse(
            shouldRequestBringIntoView(
                isFocused = true,
                currentHeightPx = 120,
                lastRequestedHeightPx = 320,
                focusJustGained = false,
                imeJustSettled = false,
            ),
        )
    }

    @Test
    fun shouldAutoFocusOnExpandTransitionOnlyTriggersOnFalseToTrueOutsideInspection() {
        assertTrue(
            shouldAutoFocusOnExpandTransition(
                previousExpanded = false,
                currentExpanded = true,
                isInspectionMode = false,
            ),
        )
        assertFalse(
            shouldAutoFocusOnExpandTransition(
                previousExpanded = true,
                currentExpanded = true,
                isInspectionMode = false,
            ),
        )
        assertFalse(
            shouldAutoFocusOnExpandTransition(
                previousExpanded = true,
                currentExpanded = false,
                isInspectionMode = false,
            ),
        )
        assertFalse(
            shouldAutoFocusOnExpandTransition(
                previousExpanded = false,
                currentExpanded = true,
                isInspectionMode = true,
            ),
        )
    }
}
