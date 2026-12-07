// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.activity

import android.os.Looper
import android.preference.CheckBoxPreference
import android.preference.PreferenceManager
import androidx.core.content.edit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowAlertDialog
import ru.orangesoftware.financisto.R
import ru.orangesoftware.financisto.dialog.PinDialogPreference
import ru.orangesoftware.financisto.utils.MyPreferences
import ru.orangesoftware.financisto.utils.PinCodec
import ru.orangesoftware.financisto.utils.PinProtection

@RunWith(RobolectricTestRunner::class)
class PreferencesActivityPinTest {

    @Suppress("DEPRECATION")
    private fun launchPreferences(
        pinProtected: Boolean,
        storedPin: String? = null,
    ): PreferencesActivity {
        val context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            putBoolean("pin_protection", pinProtected)
            if (storedPin == null) {
                remove("pin")
            } else {
                putString("pin", storedPin)
            }
        }
        PinProtection.pinUnlock(context)
        return Robolectric.buildActivity(PreferencesActivity::class.java).setup().get()
    }

    @Test
    @Suppress("DEPRECATION")
    fun showsMissingPinIndicatorWhenProtectionEnabledWithoutPin() {
        val activity = launchPreferences(pinProtected = true, storedPin = null)
        val screen = activity.preferenceScreen
        val pinProtection = screen.findPreference("pin_protection") as CheckBoxPreference
        val pinPref = screen.findPreference("pin") as PinDialogPreference

        assertEquals(
            activity.getString(R.string.pin_protection_not_set_summary),
            pinProtection.summary?.toString(),
        )
        assertEquals(activity.getString(R.string.set_pin), pinPref.title?.toString())
        assertEquals(activity.getString(R.string.pin_not_set_summary), pinPref.summary?.toString())
    }

    @Test
    @Suppress("DEPRECATION")
    fun enablingPinProtectionWithoutPinPromptsForPinAndEnablesAfterSave() {
        val activity = launchPreferences(pinProtected = false, storedPin = null)
        val screen = activity.preferenceScreen
        val pinProtection = screen.findPreference("pin_protection") as CheckBoxPreference
        val pinPref = screen.findPreference("pin") as PinDialogPreference

        val listener = pinProtection.onPreferenceChangeListener
        assertNotNull(listener)
        val shouldPersistImmediately = listener!!.onPreferenceChange(pinProtection, true)

        assertFalse(shouldPersistImmediately)
        assertFalse(pinProtection.isChecked)
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        assertNotNull(dialog)
        assertTrue(dialog.isShowing)

        pinPref.onSuccess(PinCodec.encode("1234"))

        assertTrue(pinProtection.isChecked)
        assertFalse(MyPreferences.getPin(activity).isNullOrEmpty())
        assertEquals(activity.getString(R.string.change_pin), pinPref.title?.toString())
        assertEquals(activity.getString(R.string.pin_warning), pinPref.summary?.toString())
        assertEquals(
            activity.getString(R.string.pin_protection_summary),
            pinProtection.summary?.toString(),
        )
    }

    @Test
    @Suppress("DEPRECATION")
    fun dismissingSetPinDialogLeavesProtectionDisabled() {
        val activity = launchPreferences(pinProtected = false, storedPin = null)
        val screen = activity.preferenceScreen
        val pinProtection = screen.findPreference("pin_protection") as CheckBoxPreference
        val pinPref = screen.findPreference("pin") as PinDialogPreference

        val listener = pinProtection.onPreferenceChangeListener!!
        assertFalse(listener.onPreferenceChange(pinProtection, true))

        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        assertNotNull(dialog)
        dialog.dismiss()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertFalse(pinProtection.isChecked)

        pinPref.onSuccess(PinCodec.encode("1234"))
        assertFalse(pinProtection.isChecked)
    }

    @Test
    @Suppress("DEPRECATION")
    fun enablingPinProtectionWithExistingPinAllowsEnableWithoutDialog() {
        val activity = launchPreferences(
            pinProtected = false,
            storedPin = PinCodec.encode("1234"),
        )
        val screen = activity.preferenceScreen
        val pinProtection = screen.findPreference("pin_protection") as CheckBoxPreference

        val listener = pinProtection.onPreferenceChangeListener!!
        assertTrue(listener.onPreferenceChange(pinProtection, true))
        assertNull(ShadowAlertDialog.getLatestAlertDialog())
    }
}
