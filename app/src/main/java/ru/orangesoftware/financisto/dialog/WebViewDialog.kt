// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.dialog

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import ru.orangesoftware.financisto.R
import ru.orangesoftware.financisto.ui.web.FinancistoWebKitConfig
import ru.orangesoftware.financisto.utils.Utils
import timber.log.Timber

object WebViewDialog {

    private const val KEY_LONG_VERSION_CODE = "longVersionCode"
    private const val UNKNOWN_VERSION_CODE = -1L
    private const val UNKNOWN_LEGACY_VERSION_CODE = -1

    @JvmStatic
    fun checkVersionAndShowWhatsNewIfNeeded(activity: Activity): String {
        return try {
            val info: PackageInfo? = Utils.getPackageInfo(activity)
            val preferences: SharedPreferences = activity.getPreferences(Context.MODE_PRIVATE)
            val newVersionCode = info?.longVersionCode ?: UNKNOWN_VERSION_CODE
            val oldVersionCode = readLongVersionCode(preferences)
            if (newVersionCode > oldVersionCode) {
                preferences.edit().putLong(KEY_LONG_VERSION_CODE, newVersionCode).apply()
                showWhatsNew(activity)
            }
            "v. ${info?.versionName.orEmpty()}"
        } catch (ex: PackageManager.NameNotFoundException) {
            Timber.w(ex, "Failed to resolve package info for version check")
            "Free"
        }
    }

    @JvmStatic
    fun showWhatsNew(context: Context) {
        showHTMDialog(context, "whatsnew.htm", R.string.whats_new)
    }

    @JvmStatic
    fun showHTMDialog(context: Context, fileName: String, dialogTitleResId: Int) {
        val webView = FinancistoWebKitConfig.createConfiguredWebView(context)
        val url = FinancistoWebKitConfig.assetUrl(fileName)
        FinancistoWebKitConfig.navigateWebView(webView, url)
        AlertDialog.Builder(context)
            .setView(webView)
            .setTitle(dialogTitleResId)
            .setPositiveButton(R.string.ok, null)
            .setOnDismissListener { FinancistoWebKitConfig.destroyWebViewSafely(webView) }
            .show()
    }

    private fun readLongVersionCode(preferences: SharedPreferences): Long {
        return try {
            preferences.getLong(KEY_LONG_VERSION_CODE, UNKNOWN_VERSION_CODE)
        } catch (ex: ClassCastException) {
            Timber.d(ex, "Migrating legacy Int preference %s to Long", KEY_LONG_VERSION_CODE)
            val legacyVersionCode = preferences.getInt(KEY_LONG_VERSION_CODE, UNKNOWN_LEGACY_VERSION_CODE).toLong()
            preferences.edit().putLong(KEY_LONG_VERSION_CODE, legacyVersionCode).apply()
            legacyVersionCode
        }
    }
}
