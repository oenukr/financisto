// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.appfunctions

import android.content.Context
import androidx.appfunctions.AppFunctionSearchSpec
import androidx.appfunctions.testing.AppFunctionTestRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TransactionAppFunctionsIntegrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @get:Rule
    val appFunctionTestRule = AppFunctionTestRule(context)

    @Test
    fun appFunctionManagerDiscoversDeclaredTransactionFunctions() = runBlocking {
        val manager = appFunctionTestRule.getAppFunctionManager()
        val functions = manager.searchAppFunctions(
            AppFunctionSearchSpec(packageNames = setOf(context.packageName)),
        )
        val ids = functions.map { it.id }.toSet()

        assertTrue(
            "Expected prepareReceiptTransaction to be discovered, found: $ids",
            PREPARE_RECEIPT_ID in ids,
        )
        assertTrue(
            "Expected openDraft to be discovered, found: $ids",
            OPEN_DRAFT_ID in ids,
        )
        assertTrue(manager.isAppFunctionEnabled(PREPARE_RECEIPT_ID))
        assertTrue(manager.isAppFunctionEnabled(OPEN_DRAFT_ID))

        val functionsById = functions.associateBy { it.id }
        val prepareHints = functionsById.getValue(PREPARE_RECEIPT_ID).behaviorHints
        assertNotNull(prepareHints)
        assertEquals(true, prepareHints?.isReadOnly)
        assertEquals(false, prepareHints?.isDestructive)
        assertEquals(true, prepareHints?.isIdempotent)
        assertEquals(false, prepareHints?.isOpenWorld)

        val openDraftHints = functionsById.getValue(OPEN_DRAFT_ID).behaviorHints
        assertNotNull(openDraftHints)
        assertFalse(openDraftHints?.isReadOnly ?: true)
        assertTrue(openDraftHints?.isDestructive ?: false)
        assertFalse(openDraftHints?.isIdempotent ?: true)
        assertFalse(openDraftHints?.isOpenWorld ?: true)
    }

    private companion object {
        const val PREPARE_RECEIPT_ID =
            "ru.orangesoftware.financisto.appfunctions.TransactionAppFunctions#prepareReceiptTransaction"
        const val OPEN_DRAFT_ID =
            "ru.orangesoftware.financisto.appfunctions.TransactionAppFunctions#openDraft"
    }
}
