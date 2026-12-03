// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.security

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.preference.PreferenceManager
import androidx.compose.runtime.snapshots.Snapshot
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koin.core.context.GlobalContext
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import ru.orangesoftware.financisto.BuildConfig
import ru.orangesoftware.financisto.activity.PinActivity
import ru.orangesoftware.financisto.activity.ScheduledAlarmReceiver
import ru.orangesoftware.financisto.activity.TransactionActivity
import ru.orangesoftware.financisto.activity.TransferActivity
import ru.orangesoftware.financisto.app.TRANSFORM_DISPATCHER
import ru.orangesoftware.financisto.db.AbstractDbTest
import ru.orangesoftware.financisto.db.DatabaseAdapter
import ru.orangesoftware.financisto.model.Transaction
import ru.orangesoftware.financisto.model.TransactionInfo
import ru.orangesoftware.financisto.service.RecurrenceScheduler
import ru.orangesoftware.financisto.test.AccountBuilder
import ru.orangesoftware.financisto.test.CurrencyBuilder
import ru.orangesoftware.financisto.transaction.ComposeTransactionActivity
import ru.orangesoftware.financisto.transaction.TransactionEntryRouter
import ru.orangesoftware.financisto.transaction.model.TransactionDraft
import ru.orangesoftware.financisto.transaction.model.TransactionLaunchArgs
import ru.orangesoftware.financisto.transaction.model.TransactionMode
import ru.orangesoftware.financisto.transaction.mvi.TransactionIntent
import ru.orangesoftware.financisto.transaction.mvi.TransactionUiState
import ru.orangesoftware.financisto.utils.CurrencyCache
import ru.orangesoftware.financisto.utils.PinProtection
import java.util.Date

class IntentSecurityHardeningTest : AbstractDbTest() {

    @Test
    fun recurrenceSchedulerPendingIntentIsImmutable() {
        val scheduler = RecurrenceScheduler(db)
        val now = 1_700_000_000_000L
        val tx = TransactionInfo().apply {
            id = 42L
            nextDateTime = Date(now + 60_000L)
        }

        assertTrue(scheduler.scheduleAlarm(context, tx, now))

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val matchingAlarm = shadowOf(alarmManager).scheduledAlarms.firstOrNull { alarm ->
            val op = alarm.operation ?: return@firstOrNull false
            shadowOf(op).savedIntent.component?.className == ScheduledAlarmReceiver::class.java.name
        }
        assertNotNull(matchingAlarm)
        val shadowPendingIntent = shadowOf(requireNotNull(matchingAlarm).operation)
        assertTrue(shadowPendingIntent.flags and PendingIntent.FLAG_IMMUTABLE != 0)
    }

    @Test
    fun recurrenceSchedulerCancelsLegacyMutablePendingIntentOnRescheduleAndCancel() {
        val scheduler = RecurrenceScheduler(db)
        val now = 1_700_000_000_000L
        val txId = 42L
        val tx = TransactionInfo().apply {
            id = txId
            nextDateTime = Date(now + 60_000L)
        }
        val legacyIntent = Intent("ru.orangesoftware.financisto.SCHEDULED_ALARM").apply {
            setClass(context, ScheduledAlarmReceiver::class.java)
            putExtra(RecurrenceScheduler.SCHEDULED_TRANSACTION_ID, txId)
        }
        val legacyCreateFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val legacyPendingIntent = PendingIntent.getBroadcast(
            context,
            txId.toInt(),
            legacyIntent,
            legacyCreateFlags,
        )
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now + 30_000L, legacyPendingIntent)

        assertTrue(scheduler.scheduleAlarm(context, tx, now))

        val legacyLookupFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_NO_CREATE
        }
        assertNull(PendingIntent.getBroadcast(context, txId.toInt(), legacyIntent, legacyLookupFlags))

        val scheduledAlarms = shadowOf(alarmManager).scheduledAlarms.filter { alarm ->
            val op = alarm.operation ?: return@filter false
            shadowOf(op).savedIntent.component?.className == ScheduledAlarmReceiver::class.java.name
        }
        assertEquals(1, scheduledAlarms.size)
        val scheduledFlags = shadowOf(requireNotNull(scheduledAlarms.single().operation)).flags
        assertTrue(scheduledFlags and PendingIntent.FLAG_IMMUTABLE != 0)
        assertEquals(0, scheduledFlags and PendingIntent.FLAG_MUTABLE)

        scheduler.cancelPendingIntentForSchedule(context, txId)

        assertTrue(
            shadowOf(alarmManager).scheduledAlarms.none { alarm ->
                val op = alarm.operation ?: return@none false
                shadowOf(op).savedIntent.component?.className == ScheduledAlarmReceiver::class.java.name
            }
        )
        assertNull(PendingIntent.getBroadcast(context, txId.toInt(), legacyIntent, legacyLookupFlags))
        assertNull(
            PendingIntent.getBroadcast(
                context,
                txId.toInt(),
                legacyIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
        )
    }

    @Test
    fun transactionFromIntentAsSplitHandlesNullAndRoundTrip() {
        assertNull(Transaction.fromIntentAsSplit(null))

        val original = Transaction().apply {
            id = 7L
            fromAmount = -1250L
            note = "Split part"
        }
        val intent = Intent()
        original.toIntentAsSplit(intent)

        val restored = Transaction.fromIntentAsSplit(intent)
        assertNotNull(restored)
        assertEquals(7L, restored.id)
        assertEquals(-1250L, restored.fromAmount)
        assertEquals("Split part", restored.note)
    }

    @Test
    fun sensitiveActivitiesAreNotExportedAndUnconfiguredDropboxAuthIsDisabled() {
        val pm = context.packageManager
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS
        val nonExportedClasses = listOf(
            TransactionActivity::class.java.name,
            TransferActivity::class.java.name,
            ComposeTransactionActivity::class.java.name,
            PinActivity::class.java.name,
        )
        nonExportedClasses.forEach { className ->
            val info = pm.getActivityInfo(ComponentName(context, className), flags)
            assertFalse("Expected $className to have exported=false", info.exported)
        }

        val dropboxAuthInfo = pm.getActivityInfo(
            ComponentName(context, "com.dropbox.core.android.AuthActivity"),
            flags,
        )
        if (BuildConfig.DROPBOX_APP_KEY.isEmpty()) {
            assertFalse("Expected AuthActivity to be disabled by default", dropboxAuthInfo.enabled)
            assertFalse("Expected AuthActivity to be non-exported by default", dropboxAuthInfo.exported)
        }
    }

    @Test
    fun onNewIntentUpdatesStoredIntentInPinActivity() {
        val pinController = Robolectric.buildActivity(PinActivity::class.java, Intent()).create()
        val pinActivity = pinController.get()
        val updatedPinIntent = Intent("ru.orangesoftware.financisto.TEST_PIN")
        pinController.newIntent(updatedPinIntent)
        assertSame(updatedPinIntent, pinActivity.intent)
        pinController.destroy()
    }

    @Test
    fun composeTransactionActivityRetainsBlankNewPinPolicyAcrossOnNewIntentAndRecreation() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit(commit = true) {
            putBoolean("pin_protection", true)
            putString("pin", "1234")
            putBoolean("pin_protection_lock_transaction", false)
        }
        PinProtection.pinUnlock(context)

        val dispatcherOverride = module {
            single<CoroutineDispatcher>(TRANSFORM_DISPATCHER) { Dispatchers.Main.immediate }
        }
        val koin = GlobalContext.get()
        koin.loadModules(listOf(dispatcherOverride), allowOverride = true)
        val accountId = createTestCashAccountId(koin.get())

        val initialIntent = TransactionEntryRouter.createNewIntent(context, accountId = accountId)
        val controller = Robolectric.buildActivity(ComposeTransactionActivity::class.java, initialIntent).setup()
        try {
            val activity = controller.get()
            awaitReady(activity)
            assertFalse(activity.shouldLockScreen())

            activity.viewModel.onIntent(TransactionIntent.UpdateNote("Manual unsaved edit"))
            Snapshot.sendApplyNotifications()
            ShadowLooper.idleMainLooper()

            val draft = sampleAiDraft(accountId)
            controller.newIntent(TransactionEntryRouter.createAiDraftIntent(context, draft))
            Snapshot.sendApplyNotifications()
            ShadowLooper.idleMainLooper()

            assertFalse(activity.isFinishing)
            assertEquals(draft, activity.pendingAiDraftPrompt)
            assertTrue(TransactionEntryRouter.resolveLaunchArgs(activity.intent) is TransactionLaunchArgs.BlankNew)
            assertFalse(activity.shouldLockScreen())

            controller.recreate()
            val recreated = controller.get()
            awaitReady(recreated)
            assertTrue(recreated.viewModel.effectiveLaunchArgs is TransactionLaunchArgs.BlankNew)
            assertFalse(recreated.shouldLockScreen())
        } finally {
            controller.destroy()
            PinProtection.immediateLock(context)
            prefs.edit(commit = true) {
                remove("pin_protection")
                remove("pin")
                remove("pin_protection_lock_transaction")
            }
            koin.unloadModules(listOf(dispatcherOverride))
        }
    }

    private fun createTestCashAccountId(koinDb: DatabaseAdapter): Long {
        val usd = CurrencyBuilder.withDb(koinDb)
            .name("USD")
            .title("Dollar")
            .symbol("$")
            .makeDefault()
            .create()
        val account = AccountBuilder.withDb(koinDb).title("Cash").currency(usd).create()
        CurrencyCache.initialize(koinDb)
        return account.id
    }

    private fun sampleAiDraft(accountId: Long): TransactionDraft = TransactionDraft(
        draftId = "security-test-draft",
        mode = TransactionMode.EXPENSE,
        amountMinor = 1000L,
        fromAccountId = accountId,
        note = "Coffee",
        dateTimeMillis = 1_700_000_000_000L,
    )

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
        assertTrue(activity.viewModel.uiState.value is TransactionUiState.Ready)
    }
}
