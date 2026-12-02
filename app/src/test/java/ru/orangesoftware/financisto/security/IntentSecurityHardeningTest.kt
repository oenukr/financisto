// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.security

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import ru.orangesoftware.financisto.activity.PinActivity
import ru.orangesoftware.financisto.activity.ScheduledAlarmReceiver
import ru.orangesoftware.financisto.activity.TransactionActivity
import ru.orangesoftware.financisto.activity.TransferActivity
import ru.orangesoftware.financisto.db.AbstractDbTest
import ru.orangesoftware.financisto.model.Transaction
import ru.orangesoftware.financisto.model.TransactionInfo
import ru.orangesoftware.financisto.service.RecurrenceScheduler
import ru.orangesoftware.financisto.transaction.ComposeTransactionActivity
import ru.orangesoftware.financisto.transaction.TransactionEntryRouter
import ru.orangesoftware.financisto.transaction.model.TransactionDraft
import ru.orangesoftware.financisto.transaction.model.TransactionMode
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
        assertFalse("Expected AuthActivity to be disabled by default", dropboxAuthInfo.enabled)
        assertFalse("Expected AuthActivity to be non-exported by default", dropboxAuthInfo.exported)
    }

    @Test
    fun onNewIntentUpdatesStoredIntentInPinAndComposeTransactionActivities() {
        val pinController = Robolectric.buildActivity(PinActivity::class.java, Intent()).create()
        val pinActivity = pinController.get()
        val updatedPinIntent = Intent("ru.orangesoftware.financisto.TEST_PIN")
        pinController.newIntent(updatedPinIntent)
        assertSame(updatedPinIntent, pinActivity.intent)
        pinController.destroy()

        val initialIntent = TransactionEntryRouter.createNewIntent(context, accountId = 1L)
        val composeController = Robolectric.buildActivity(
            ComposeTransactionActivity::class.java,
            initialIntent,
        ).create()
        val composeActivity = composeController.get()
        val draft = TransactionDraft(
            draftId = "security-test-draft",
            mode = TransactionMode.EXPENSE,
            amountMinor = 1000L,
            fromAccountId = 1L,
            note = "Coffee",
            dateTimeMillis = 1_700_000_000_000L,
        )
        val updatedComposeIntent = TransactionEntryRouter.createAiDraftIntent(context, draft)
        composeController.newIntent(updatedComposeIntent)
        assertSame(updatedComposeIntent, composeActivity.intent)
        composeController.destroy()
    }
}
