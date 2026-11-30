// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.dialog

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.edit
import ru.orangesoftware.financisto.R
import ru.orangesoftware.financisto.ui.web.FinancistoWebKitConfig
import ru.orangesoftware.financisto.ui.web.WebViewCallbacks
import ru.orangesoftware.financisto.utils.Utils
import timber.log.Timber
import kotlin.math.roundToInt

object WebViewDialog {

    private const val KEY_LONG_VERSION_CODE = "longVersionCode"
    private const val UNKNOWN_VERSION_CODE = -1L
    private const val UNKNOWN_LEGACY_VERSION_CODE = -1
    private const val RECOVERY_PADDING_DP = 24
    private const val RECOVERY_SPACING_DP = 16

    @JvmStatic
    fun checkVersionAndShowWhatsNewIfNeeded(activity: Activity): String {
        return try {
            val info: PackageInfo? = Utils.getPackageInfo(activity)
            val preferences: SharedPreferences = activity.getPreferences(Context.MODE_PRIVATE)
            val newVersionCode = info?.longVersionCode ?: UNKNOWN_VERSION_CODE
            val oldVersionCode = readLongVersionCode(preferences)
            if (newVersionCode > oldVersionCode) {
                preferences.edit { putLong(KEY_LONG_VERSION_CODE, newVersionCode) }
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
        val container = FrameLayout(context)
        val url = FinancistoWebKitConfig.assetUrl(fileName)
        var activeWebView: WebView? = null
        var isDismissed = false

        fun mountWebView() {
            if (isDismissed) {
                return
            }
            val webView = FinancistoWebKitConfig.createConfiguredWebView(
                context = context,
                callbacks = WebViewCallbacks(
                    onRenderProcessGone = {
                        activeWebView = null
                        if (!isDismissed) {
                            container.removeAllViews()
                            container.addView(createRecoveryView(context, ::mountWebView))
                        }
                    },
                ),
            )
            activeWebView = webView
            container.removeAllViews()
            container.addView(
                webView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
            FinancistoWebKitConfig.navigateWebView(webView, url)
        }

        mountWebView()
        AlertDialog.Builder(context)
            .setView(container)
            .setTitle(dialogTitleResId)
            .setPositiveButton(R.string.ok, null)
            .setOnDismissListener {
                isDismissed = true
                activeWebView?.let(FinancistoWebKitConfig::destroyWebViewSafely)
                activeWebView = null
            }
            .show()
    }

    private fun createRecoveryView(
        context: Context,
        onRetry: () -> Unit,
    ): View {
        val density = context.resources.displayMetrics.density
        val paddingPx = (RECOVERY_PADDING_DP * density).roundToInt()
        val spacingPx = (RECOVERY_SPACING_DP * density).roundToInt()

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(paddingPx, paddingPx, paddingPx, paddingPx)

            addView(
                TextView(context).apply {
                    setText(R.string.webview_renderer_crashed)
                    gravity = Gravity.CENTER
                },
            )
            addView(
                Button(context).apply {
                    setText(R.string.retry)
                    setOnClickListener { onRetry() }
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    topMargin = spacingPx
                },
            )
        }
    }

    private fun readLongVersionCode(preferences: SharedPreferences): Long {
        return try {
            preferences.getLong(KEY_LONG_VERSION_CODE, UNKNOWN_VERSION_CODE)
        } catch (ex: ClassCastException) {
            Timber.d(ex, "Migrating legacy Int preference %s to Long", KEY_LONG_VERSION_CODE)
            val legacyVersionCode = preferences.getInt(KEY_LONG_VERSION_CODE, UNKNOWN_LEGACY_VERSION_CODE).toLong()
            preferences.edit { putLong(KEY_LONG_VERSION_CODE, legacyVersionCode) }
            legacyVersionCode
        }
    }
}
