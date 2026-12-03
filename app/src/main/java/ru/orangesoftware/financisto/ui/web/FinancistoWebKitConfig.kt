// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.ui.web

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.OptIn
import androidx.webkit.NavigationParameters
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import timber.log.Timber
import java.util.Locale
import java.util.WeakHashMap

object FinancistoWebKitConfig {

    const val ASSET_HOST: String = "appassets.androidplatform.net"
    const val ASSET_BASE_URL: String = "https://$ASSET_HOST/assets/"

    private const val ASSET_PATH_PREFIX: String = "/assets/"
    private const val FINANCISTO_HOST: String = "financisto.com"
    private const val FINANCISTO_WWW_HOST: String = "www.financisto.com"
    private const val SCHEME_HTTP: String = "http"
    private const val SCHEME_HTTPS: String = "https"
    private const val SCHEME_MAILTO: String = "mailto"
    private val ALLOWED_EXTERNAL_SCHEMES: Set<String> = setOf(SCHEME_HTTPS, SCHEME_HTTP, SCHEME_MAILTO)

    private val destroyedWebViews = WeakHashMap<WebView, Boolean>()

    fun assetUrl(assetFileName: String): String {
        val normalizedName = assetFileName.trimStart('/')
        return "$ASSET_BASE_URL$normalizedName"
    }

    fun isInAppUri(uri: Uri?): Boolean {
        val scheme = uri?.scheme?.lowercase(Locale.ROOT)
        val host = uri?.host?.lowercase(Locale.ROOT)
        return when {
            scheme == SCHEME_HTTPS && host == ASSET_HOST -> true
            (scheme == SCHEME_HTTPS || scheme == SCHEME_HTTP) &&
                (host == FINANCISTO_HOST || host == FINANCISTO_WWW_HOST) -> true
            else -> false
        }
    }

    fun createAssetLoader(context: Context): WebViewAssetLoader {
        return WebViewAssetLoader.Builder()
            .setDomain(ASSET_HOST)
            .addPathHandler(
                ASSET_PATH_PREFIX,
                WebViewAssetLoader.AssetsPathHandler(context.applicationContext),
            )
            .build()
    }

    fun applySecureWebSettings(settings: WebSettings) {
        settings.javaScriptEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.domStorageEnabled = false
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, true)
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
            WebSettingsCompat.setSafeBrowsingEnabled(settings, true)
        }
    }

    @OptIn(WebViewCompat.ExperimentalNavigate::class)
    fun navigateWebView(
        webView: WebView,
        url: String,
        replaceHistory: Boolean = false,
    ) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEBVIEW_NAVIGATE_EXPERIMENTAL_V1)) {
            val params = NavigationParameters.Builder()
                .setShouldReplaceCurrentEntry(replaceHistory)
                .build()
            WebViewCompat.navigate(webView, url, params)
        } else {
            webView.loadUrl(url)
        }
    }

    fun openExternalUri(
        context: Context,
        uri: Uri,
    ): Boolean {
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        return if (scheme !in ALLOWED_EXTERNAL_SCHEMES) {
            Timber.w("Blocked external URI with disallowed scheme: %s", scheme)
            false
        } else {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            try {
                context.startActivity(intent)
                true
            } catch (ex: ActivityNotFoundException) {
                Timber.w(ex, "No activity found to open external URI: %s", uri)
                false
            } catch (ex: SecurityException) {
                Timber.w(ex, "Security error opening external URI: %s", uri)
                false
            }
        }
    }

    fun destroyWebViewSafely(webView: WebView) {
        val shouldDestroy = synchronized(destroyedWebViews) {
            if (destroyedWebViews.containsKey(webView)) {
                false
            } else {
                destroyedWebViews[webView] = true
                true
            }
        }
        if (!shouldDestroy) {
            return
        }
        webView.stopLoading()
        webView.webViewClient = WebViewClient()
        webView.webChromeClient = null
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.removeAllViews()
        webView.destroy()
    }

    fun createConfiguredWebView(
        context: Context,
        onExternalUri: (Uri) -> Unit = { uri -> openExternalUri(context, uri) },
        callbacks: WebViewCallbacks = WebViewCallbacks(),
    ): WebView {
        return WebView(context).apply {
            applySecureWebSettings(settings)
            webViewClient = FinancistoWebViewClient(
                assetLoader = createAssetLoader(context),
                onExternalUri = onExternalUri,
                callbacks = callbacks,
            )
            if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_VIEW_RENDERER_CLIENT_BASIC_USAGE)) {
                WebViewCompat.setWebViewRenderProcessClient(this, FinancistoRenderProcessClient())
            }
        }
    }
}
