// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.ui.web

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ru.orangesoftware.financisto.R
import java.util.concurrent.atomic.AtomicReference

@Composable
fun FinancistoWebView(
    url: String,
    reloadNonce: Int,
    rendererGeneration: Int,
    loadState: WebPageLoadState,
    onPageLoadStarted: () -> Unit,
    onPageLoadFinished: () -> Unit,
    onPageLoadError: (String?) -> Unit,
    onRenderProcessGone: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnPageLoadStarted by rememberUpdatedState(onPageLoadStarted)
    val currentOnPageLoadFinished by rememberUpdatedState(onPageLoadFinished)
    val currentOnPageLoadError by rememberUpdatedState(onPageLoadError)
    val currentOnRenderProcessGone by rememberUpdatedState(onRenderProcessGone)
    val surfaceColorArgb = MaterialTheme.colorScheme.surface.toArgb()

    Box(modifier = modifier.fillMaxSize()) {
        val isRendererCrashed =
            (loadState as? WebPageLoadState.Error)?.reason == WebPageErrorReason.RENDERER_CRASHED
        if (!isRendererCrashed) {
            FinancistoAndroidWebView(
                url = url,
                reloadNonce = reloadNonce,
                rendererGeneration = rendererGeneration,
                surfaceColorArgb = surfaceColorArgb,
                onPageLoadStarted = { currentOnPageLoadStarted() },
                onPageLoadFinished = { currentOnPageLoadFinished() },
                onPageLoadError = { description -> currentOnPageLoadError(description) },
                onRenderProcessGone = { currentOnRenderProcessGone() },
            )
        }

        if (loadState is WebPageLoadState.Loading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
            )
        }

        if (loadState is WebPageLoadState.Error) {
            WebPageErrorOverlay(
                error = loadState,
                onRetry = onRetry,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun FinancistoAndroidWebView(
    url: String,
    reloadNonce: Int,
    rendererGeneration: Int,
    surfaceColorArgb: Int,
    onPageLoadStarted: () -> Unit,
    onPageLoadFinished: () -> Unit,
    onPageLoadError: (String?) -> Unit,
    onRenderProcessGone: () -> Unit,
) {
    key(rendererGeneration) {
        val lastRequest = remember { AtomicReference<Triple<String?, Int, Int>?>(null) }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                val callbacks = WebViewCallbacks(
                    onPageStarted = { onPageLoadStarted() },
                    onPageFinished = { onPageLoadFinished() },
                    onMainFrameError = { _, description -> onPageLoadError(description) },
                    onRenderProcessGone = { onRenderProcessGone() },
                )
                FinancistoWebKitConfig.createConfiguredWebView(
                    context = context,
                    callbacks = callbacks,
                ).apply {
                    setBackgroundColor(surfaceColorArgb)
                }
            },
            update = { webView ->
                webView.setBackgroundColor(surfaceColorArgb)
                val currentRequest = Triple(url, reloadNonce, rendererGeneration)
                val previous = lastRequest.get()
                if (previous != currentRequest) {
                    val replaceHistory = previous != null && previous.third == rendererGeneration
                    lastRequest.set(currentRequest)
                    FinancistoWebKitConfig.navigateWebView(
                        webView = webView,
                        url = url,
                        replaceHistory = replaceHistory,
                    )
                }
            },
            onRelease = { webView ->
                FinancistoWebKitConfig.destroyWebViewSafely(webView)
            },
        )
    }
}

@Composable
private fun WebPageErrorOverlay(
    error: WebPageLoadState.Error,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val messageRes = if (error.reason == WebPageErrorReason.RENDERER_CRASHED) {
        R.string.webview_renderer_crashed
    } else {
        R.string.webview_load_error
    }
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(48.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(messageRes),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            val detail = error.detail
            if (!detail.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Button(onClick = onRetry) {
                Text(text = stringResource(R.string.retry))
            }
        }
    }
}
