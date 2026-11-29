// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.dialog

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowLooper
import ru.orangesoftware.financisto.R

@RunWith(RobolectricTestRunner::class)
class WebViewDialogTest {

    private lateinit var activity: Activity
    private lateinit var preferences: SharedPreferences

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        preferences = activity.getPreferences(Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
    }

    @Test
    fun firstRun_writesLongVersionCodeAndShowsDialog() {
        installPackageVersion(versionCode = 100L, versionName = "1.8.0")

        val versionLabel = WebViewDialog.checkVersionAndShowWhatsNewIfNeeded(activity)
        ShadowLooper.idleMainLooper()

        assertEquals("v. 1.8.0", versionLabel)
        assertEquals(100L, preferences.all[KEY_LONG_VERSION_CODE])
        assertEquals(100L, preferences.getLong(KEY_LONG_VERSION_CODE, -1L))

        val dialogs = ShadowAlertDialog.getShownDialogs()
        assertEquals(1, dialogs.size)
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        assertNotNull(dialog)
        assertTrue(dialog.isShowing)
        assertEquals(activity.getString(R.string.whats_new), shadowOf(dialog).title)

        dialog.dismiss()
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun secondRunWithSameVersion_readsLongWithoutClassCastExceptionAndDoesNotReshowDialog() {
        installPackageVersion(versionCode = 100L, versionName = "1.8.0")

        WebViewDialog.checkVersionAndShowWhatsNewIfNeeded(activity)
        ShadowLooper.idleMainLooper()
        assertEquals(1, ShadowAlertDialog.getShownDialogs().size)
        ShadowAlertDialog.getLatestAlertDialog().dismiss()
        ShadowLooper.idleMainLooper()

        val versionLabel = WebViewDialog.checkVersionAndShowWhatsNewIfNeeded(activity)
        ShadowLooper.idleMainLooper()

        assertEquals("v. 1.8.0", versionLabel)
        assertEquals(100L, preferences.getLong(KEY_LONG_VERSION_CODE, -1L))
        assertEquals(1, ShadowAlertDialog.getShownDialogs().size)
    }

    @Test
    fun higherVersion_triggersDialogAndUpdatesStoredLong() {
        preferences.edit().putLong(KEY_LONG_VERSION_CODE, 100L).commit()
        installPackageVersion(versionCode = 122L, versionName = "1.8.3")

        val versionLabel = WebViewDialog.checkVersionAndShowWhatsNewIfNeeded(activity)
        ShadowLooper.idleMainLooper()

        assertEquals("v. 1.8.3", versionLabel)
        assertEquals(122L, preferences.all[KEY_LONG_VERSION_CODE])
        assertEquals(122L, preferences.getLong(KEY_LONG_VERSION_CODE, -1L))

        val dialogs = ShadowAlertDialog.getShownDialogs()
        assertEquals(1, dialogs.size)
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        assertNotNull(dialog)
        assertTrue(dialog.isShowing)

        dialog.dismiss()
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun legacyIntVersionCode_migratesToLongAndShowsDialogWhenVersionIsHigher() {
        preferences.edit().putInt(KEY_LONG_VERSION_CODE, 100).commit()
        installPackageVersion(versionCode = 122L, versionName = "1.8.3")

        val versionLabel = WebViewDialog.checkVersionAndShowWhatsNewIfNeeded(activity)
        ShadowLooper.idleMainLooper()

        assertEquals("v. 1.8.3", versionLabel)
        assertTrue(preferences.all[KEY_LONG_VERSION_CODE] is Long)
        assertEquals(122L, preferences.getLong(KEY_LONG_VERSION_CODE, -1L))
        assertEquals(1, ShadowAlertDialog.getShownDialogs().size)

        ShadowAlertDialog.getLatestAlertDialog().dismiss()
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun legacyIntVersionCode_migratesToLongWithoutShowingDialogWhenVersionMatches() {
        preferences.edit().putInt(KEY_LONG_VERSION_CODE, 122).commit()
        installPackageVersion(versionCode = 122L, versionName = "1.8.3")

        val versionLabel = WebViewDialog.checkVersionAndShowWhatsNewIfNeeded(activity)
        ShadowLooper.idleMainLooper()

        assertEquals("v. 1.8.3", versionLabel)
        assertTrue(preferences.all[KEY_LONG_VERSION_CODE] is Long)
        assertEquals(122L, preferences.getLong(KEY_LONG_VERSION_CODE, -1L))
        assertTrue(ShadowAlertDialog.getShownDialogs().isEmpty())
    }

    private fun installPackageVersion(versionCode: Long, versionName: String) {
        val packageManager = activity.packageManager
        val packageInfo = packageManager.getPackageInfo(activity.packageName, 0)
        packageInfo.longVersionCode = versionCode
        packageInfo.versionName = versionName
        shadowOf(packageManager).installPackage(packageInfo)
    }

    private companion object {
        private const val KEY_LONG_VERSION_CODE = "longVersionCode"
    }
}
