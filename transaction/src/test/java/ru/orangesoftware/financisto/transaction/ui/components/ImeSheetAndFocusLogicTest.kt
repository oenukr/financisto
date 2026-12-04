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
import ru.orangesoftware.financisto.transaction.model.CategoryOption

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
        assertFalse(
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

    @Test
    fun shouldFillSheetHeightReturnsTrueOnlyWhenEnabledAndExpandedForIme() {
        assertFalse(shouldFillSheetHeight(expandToFillHeightWhenImeActive = false, hasExpandedForIme = false))
        assertFalse(shouldFillSheetHeight(expandToFillHeightWhenImeActive = false, hasExpandedForIme = true))
        assertFalse(shouldFillSheetHeight(expandToFillHeightWhenImeActive = true, hasExpandedForIme = false))
        assertTrue(shouldFillSheetHeight(expandToFillHeightWhenImeActive = true, hasExpandedForIme = true))
    }

    @Test
    fun filterAndRankCategoriesPrioritizesModeAndMatchSpecificityWithFallback() {
        val sample = listOf(
            CategoryOption(
                id = 1L,
                parentId = 0L,
                title = "Superfood",
                fullPath = "Health > Superfood",
                level = 1,
                isIncome = false,
            ),
            CategoryOption(
                id = 2L,
                parentId = 0L,
                title = "Foodstuff",
                fullPath = "Home > Foodstuff",
                level = 1,
                isIncome = false,
            ),
            CategoryOption(id = 3L, parentId = 0L, title = "Food", fullPath = "Food", level = 0, isIncome = false),
            CategoryOption(
                id = 4L,
                parentId = 3L,
                title = "Groceries",
                fullPath = "Food > Groceries",
                level = 1,
                isIncome = false,
            ),
            CategoryOption(
                id = 5L,
                parentId = 0L,
                title = "Salary",
                fullPath = "Income > Salary",
                level = 1,
                isIncome = true,
            ),
        )

        val blankExpense = filterAndRankCategories(sample, query = "", preferredIncomeMode = false, limit = 2)
        assertEquals(listOf(1L, 2L), blankExpense.map { it.id })

        val ranked = filterAndRankCategories(sample, query = "food", preferredIncomeMode = false)
        assertEquals(listOf(3L, 2L, 1L, 4L), ranked.map { it.id })

        val blockedCrossMode = filterAndRankCategories(sample, query = "sal", preferredIncomeMode = false)
        assertTrue(blockedCrossMode.isEmpty())

        val incomeOnlyCatalog = listOf(sample.last())
        val fallbackCrossMode = filterAndRankCategories(
            incomeOnlyCatalog,
            query = "sal",
            preferredIncomeMode = false,
        )
        assertEquals(listOf(5L), fallbackCrossMode.map { it.id })

        val emptyMatch = filterAndRankCategories(sample, query = "xyz", preferredIncomeMode = false)
        assertTrue(emptyMatch.isEmpty())
    }

    @Test
    fun resolveQuickSelectCategoryIdHandlesBlankSingleAndExactMatches() {
        val cats = listOf(
            CategoryOption(id = 10L, parentId = 0L, title = "Food", fullPath = "Food", level = 0, isIncome = false),
            CategoryOption(
                id = 11L,
                parentId = 10L,
                title = "Food Court",
                fullPath = "Food > Food Court",
                level = 1,
                isIncome = false,
            ),
            CategoryOption(
                id = 12L,
                parentId = 0L,
                title = "Other",
                fullPath = "Home > Other",
                level = 1,
                isIncome = false,
            ),
            CategoryOption(
                id = 13L,
                parentId = 0L,
                title = "Other",
                fullPath = "Auto > Other",
                level = 1,
                isIncome = false,
            ),
        )
        assertNull(resolveQuickSelectCategoryId("  ", cats))
        assertEquals(10L, resolveQuickSelectCategoryId("food", cats))
        assertEquals(11L, resolveQuickSelectCategoryId("court", listOf(cats[1])))
        assertNull(resolveQuickSelectCategoryId("foo", cats))
        assertNull(resolveQuickSelectCategoryId("other", cats))
    }
}
