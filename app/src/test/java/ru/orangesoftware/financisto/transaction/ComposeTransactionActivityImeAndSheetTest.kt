// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.transaction

import android.content.Context
import android.view.Choreographer
import android.view.WindowManager
import androidx.appstate.statestore.StateStore
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.AndroidUiFrameClock
import androidx.compose.ui.platform.WindowRecomposerFactory
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koin.core.context.GlobalContext
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowLooper
import ru.orangesoftware.financisto.app.TRANSFORM_DISPATCHER
import ru.orangesoftware.financisto.appstate.AiDraftSessionKey
import ru.orangesoftware.financisto.appstate.AiDraftSessionState
import ru.orangesoftware.financisto.db.AbstractDbTest
import ru.orangesoftware.financisto.model.Account
import ru.orangesoftware.financisto.test.AccountBuilder
import ru.orangesoftware.financisto.test.CurrencyBuilder
import ru.orangesoftware.financisto.transaction.mvi.ActiveSheet
import ru.orangesoftware.financisto.transaction.mvi.ExpandedInlineField
import ru.orangesoftware.financisto.transaction.mvi.TransactionIntent
import ru.orangesoftware.financisto.transaction.mvi.TransactionUiState
import ru.orangesoftware.financisto.utils.CurrencyCache
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class ComposeTransactionActivityImeAndSheetTest : AbstractDbTest() {

    private lateinit var account: Account
    private val transformDispatcherOverride = module {
        single<CoroutineDispatcher>(TRANSFORM_DISPATCHER) { Dispatchers.Main.immediate }
    }

    override fun setUp() {
        super.setUp()
        context.getSharedPreferences(FinancistoDraftSessionStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { clear() }
        val koin = GlobalContext.get()
        Snapshot.withMutableSnapshot {
            koin.get<StateStore>().setState(AiDraftSessionKey, AiDraftSessionState())
        }
        koin.loadModules(listOf(transformDispatcherOverride), allowOverride = true)
        val koinDb = koin.get<ru.orangesoftware.financisto.db.DatabaseAdapter>()
        val usd = CurrencyBuilder.withDb(koinDb)
            .name("USD")
            .title("Dollar")
            .symbol("$")
            .makeDefault()
            .create()
        account = AccountBuilder.withDb(koinDb).title("Cash").currency(usd).create()
        CurrencyCache.initialize(koinDb)
    }

    override fun tearDown() {
        GlobalContext.get().unloadModules(listOf(transformDispatcherOverride))
        super.tearDown()
    }

    @OptIn(InternalComposeUiApi::class)
    @Test
    fun composeTransactionActivityConfiguresAdjustResizeAndComposesInlineFieldsAndSheets() {
        val factory = WindowRecomposerFactory { rootView ->
            rootView.createLifecycleAwareWindowRecomposer(
                coroutineContext = Dispatchers.Main.immediate + AndroidUiFrameClock(Choreographer.getInstance()),
            )
        }

        WindowRecomposerPolicy.withFactory(factory) {
            val controller = Robolectric.buildActivity(
                ComposeTransactionActivity::class.java,
                TransactionEntryRouter.createNewIntent(context, account.id),
            ).setup()
            try {
                val activity = controller.get()
                awaitReady(activity)

                val softInputMode = activity.window.attributes.softInputMode and
                    WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
                assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE, softInputMode)
                verifyInlineFields(activity)
                verifySheetsAndBrowserQuery(activity)
            } finally {
                controller.destroy()
            }
        }
    }

    private fun verifyInlineFields(activity: ComposeTransactionActivity) {
        listOf(ExpandedInlineField.PAYEE, ExpandedInlineField.CATEGORY, ExpandedInlineField.LOCATION).forEach { field ->
            activity.viewModel.onIntent(TransactionIntent.ToggleInlineField(field))
            repeat(3) {
                Snapshot.sendApplyNotifications()
                ShadowLooper.idleMainLooper(32, TimeUnit.MILLISECONDS)
            }
            val ready = activity.viewModel.uiState.value as TransactionUiState.Ready
            assertEquals(field, ready.expandedField)
        }
    }

    private fun verifySheetsAndBrowserQuery(activity: ComposeTransactionActivity) {
        val cases: List<Pair<TransactionIntent, (ActiveSheet?) -> Unit>> = listOf(
            TransactionIntent.OpenCategoryBrowser(initialQuery = "Food") to { sheet ->
                assertTrue("Expected CategoryBrowser, got $sheet", sheet is ActiveSheet.CategoryBrowser)
                assertEquals("Food", (sheet as ActiveSheet.CategoryBrowser).initialQuery)
            },
            TransactionIntent.OpenNewSplitEditor to { sheet ->
                assertTrue("Expected SplitItemEditor, got $sheet", sheet is ActiveSheet.SplitItemEditor)
            },
            TransactionIntent.OpenProjectPicker() to { sheet ->
                assertTrue("Expected ProjectPicker, got $sheet", sheet is ActiveSheet.ProjectPicker)
            },
        )
        cases.forEach { (intent, assertSheet) ->
            activity.viewModel.onIntent(intent)
            repeat(3) {
                Snapshot.sendApplyNotifications()
                ShadowLooper.idleMainLooper(32, TimeUnit.MILLISECONDS)
            }
            val ready = activity.viewModel.uiState.value as TransactionUiState.Ready
            assertSheet(ready.activeSheet)
            activity.viewModel.onIntent(TransactionIntent.DismissSheet)
            repeat(2) {
                Snapshot.sendApplyNotifications()
                ShadowLooper.idleMainLooper(32, TimeUnit.MILLISECONDS)
            }
            val dismissed = activity.viewModel.uiState.value as TransactionUiState.Ready
            assertNull(dismissed.activeSheet)
            assertFalse(dismissed.activeSheet is ActiveSheet.CategoryBrowser)
        }
    }

    private fun awaitReady(activity: ComposeTransactionActivity) {
        val deadline = System.currentTimeMillis() + 3_000L
        while (activity.viewModel.uiState.value !is TransactionUiState.Ready &&
            System.currentTimeMillis() < deadline
        ) {
            Snapshot.sendApplyNotifications()
            ShadowLooper.idleMainLooper()
            Thread.sleep(10L)
        }
        Snapshot.sendApplyNotifications()
        ShadowLooper.idleMainLooper()
        assertTrue(
            "Expected ComposeTransactionActivity to reach Ready, got ${activity.viewModel.uiState.value}",
            activity.viewModel.uiState.value is TransactionUiState.Ready,
        )
    }
}
