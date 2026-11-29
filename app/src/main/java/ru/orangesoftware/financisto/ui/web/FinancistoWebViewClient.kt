// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.ui.web

import android.graphics.Bitmap
import android.net.Uri
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.webkit.WebResourceErrorCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.WebViewRenderProcess
import androidx.webkit.WebViewRenderProcessClient
import timber.log.Timber

class FinancistoWebViewClient(
    private val assetLoader: WebViewAssetLoader,
    private val onExternalUri: (Uri) -> Unit,
    private val callbacks: WebViewCallbacks = WebViewCallbacks(),
) : WebViewClientCompat() {

    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest,
    ): WebResourceResponse? = assetLoader.shouldInterceptRequest(request.url)

    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean {
        val uri = request.url
        return if (FinancistoWebKitConfig.isInAppUri(uri)) {
            false
        } else {
            onExternalUri(uri)
            true
        }
    }

    override fun onPageStarted(
        view: WebView,
        url: String?,
        favicon: Bitmap?,
    ) {
        super.onPageStarted(view, url, favicon)
        callbacks.onPageStarted(url)
    }

    override fun onPageFinished(
        view: WebView,
        url: String?,
    ) {
        super.onPageFinished(view, url)
        callbacks.onPageFinished(url)
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceErrorCompat,
    ) {
        if (!request.isForMainFrame) {
            return
        }
        val errorCode = if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_RESOURCE_ERROR_GET_CODE)) {
            error.errorCode
        } else {
            null
        }
        val rawDescription: CharSequence? = if (
            WebViewFeature.isFeatureSupported(WebViewFeature.WEB_RESOURCE_ERROR_GET_DESCRIPTION)
        ) {
            error.description
        } else {
            null
        }
        val description = rawDescription?.toString()
        Timber.w(
            "WebView main-frame error (code=%s, url=%s): %s",
            errorCode,
            request.url,
            description,
        )
        callbacks.onMainFrameError(errorCode, description)
    }

    override fun onReceivedHttpError(
        view: WebView,
        request: WebResourceRequest,
        errorResponse: WebResourceResponse,
    ) {
        if (!request.isForMainFrame || errorResponse.statusCode < HTTP_STATUS_BAD_REQUEST) {
            return
        }
        val statusCode = errorResponse.statusCode
        val reasonPhrase = errorResponse.reasonPhrase
        Timber.w(
            "WebView main-frame HTTP error (status=%d, url=%s): %s",
            statusCode,
            request.url,
            reasonPhrase,
        )
        callbacks.onMainFrameError(statusCode, reasonPhrase)
    }

    override fun onRenderProcessGone(
        view: WebView,
        detail: RenderProcessGoneDetail,
    ): Boolean {
        val didCrash = detail.didCrash()
        Timber.e("WebView render process gone (didCrash=%b, url=%s)", didCrash, view.url)
        FinancistoWebKitConfig.destroyWebViewSafely(view)
        callbacks.onRenderProcessGone(didCrash)
        return true
    }

    private companion object {
        const val HTTP_STATUS_BAD_REQUEST = 400
    }
}

data class WebViewCallbacks(
    val onPageStarted: (String?) -> Unit = {},
    val onPageFinished: (String?) -> Unit = {},
    val onMainFrameError: (errorCode: Int?, description: String?) -> Unit = { _, _ -> },
    val onRenderProcessGone: (didCrash: Boolean) -> Unit = {},
)

class FinancistoRenderProcessClient : WebViewRenderProcessClient() {

    override fun onRenderProcessUnresponsive(
        view: WebView,
        renderer: WebViewRenderProcess?,
    ) {
        Timber.w("WebView render process unresponsive (url=%s); terminating", view.url)
        renderer?.terminate()
    }

    override fun onRenderProcessResponsive(
        view: WebView,
        renderer: WebViewRenderProcess?,
    ) {
        Timber.d("WebView render process responsive (url=%s)", view.url)
    }
}
