// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.ui.web

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.core.net.toUri
import androidx.webkit.WebResourceErrorCompat
import androidx.webkit.WebViewAssetLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
class FinancistoWebKitConfigTest {

    @Test
    fun assetUrlBuildsAppAssetsHttpsUrl() {
        assertEquals(
            "https://appassets.androidplatform.net/assets/whatsnew.htm",
            FinancistoWebKitConfig.assetUrl("whatsnew.htm"),
        )
        assertEquals(
            "https://appassets.androidplatform.net/assets/about.htm",
            FinancistoWebKitConfig.assetUrl("/about.htm"),
        )
    }

    @Test
    fun isInAppUriAllowsOnlyTrustedSchemesAndHosts() {
        assertTrue(
            FinancistoWebKitConfig.isInAppUri(
                "https://appassets.androidplatform.net/assets/whatsnew.htm".toUri(),
            ),
        )
        assertTrue(FinancistoWebKitConfig.isInAppUri("https://APPASSETS.ANDROIDPLATFORM.NET/assets/about.htm".toUri()))
        assertTrue(FinancistoWebKitConfig.isInAppUri("https://financisto.com/privacy.html".toUri()))
        assertTrue(FinancistoWebKitConfig.isInAppUri("http://FINANCISTO.COM/privacy.html".toUri()))
        assertTrue(FinancistoWebKitConfig.isInAppUri("https://www.financisto.com/".toUri()))

        assertFalse(
            FinancistoWebKitConfig.isInAppUri(
                "http://appassets.androidplatform.net/assets/whatsnew.htm".toUri(),
            ),
        )
        assertFalse(FinancistoWebKitConfig.isInAppUri("file:///android_asset/whatsnew.htm".toUri()))
        assertFalse(FinancistoWebKitConfig.isInAppUri("javascript:alert(1)".toUri()))
        assertFalse(FinancistoWebKitConfig.isInAppUri("mailto:support@financisto.com".toUri()))
        assertFalse(FinancistoWebKitConfig.isInAppUri("https://example.com/".toUri()))
        assertFalse(FinancistoWebKitConfig.isInAppUri(null))
    }

    @Test
    fun shouldOverrideUrlLoadingKeepsInAppAndRoutesExternalUris() {
        val assetLoader = createTestAssetLoader()
        val externalUris = mutableListOf<Uri>()
        val client = FinancistoWebViewClient(
            assetLoader = assetLoader,
            onExternalUri = { uri -> externalUris.add(uri) },
        )
        val webView = mock<WebView>()

        val inAppRequest = mockRequest("https://appassets.androidplatform.net/assets/whatsnew.htm".toUri())
        assertFalse(client.shouldOverrideUrlLoading(webView, inAppRequest))
        assertTrue(externalUris.isEmpty())

        val externalUri = "https://github.com/aorlov/financisto".toUri()
        val externalRequest = mockRequest(externalUri)
        assertTrue(client.shouldOverrideUrlLoading(webView, externalRequest))
        assertEquals(listOf(externalUri), externalUris)
    }

    @Test
    fun shouldInterceptRequestDelegatesToAssetLoader() {
        val expectedResponse = WebResourceResponse(
            "text/html",
            "UTF-8",
            ByteArrayInputStream("<html></html>".toByteArray()),
        )
        val assetUri = FinancistoWebKitConfig.assetUrl("whatsnew.htm").toUri()
        var interceptedPath: String? = null
        val assetLoader = WebViewAssetLoader.Builder()
            .setDomain(FinancistoWebKitConfig.ASSET_HOST)
            .addPathHandler("/assets/") { path ->
                interceptedPath = path
                expectedResponse
            }
            .build()

        val client = FinancistoWebViewClient(
            assetLoader = assetLoader,
            onExternalUri = {},
        )
        val request = mockRequest(assetUri)

        val actual = client.shouldInterceptRequest(mock(), request)
        assertSame(expectedResponse, actual)
        assertEquals("whatsnew.htm", interceptedPath)
    }

    @Test
    fun createAssetLoaderResolvesBundledHtmlAsset() {
        val loader = createTestAssetLoader()
        val response = loader.shouldInterceptRequest(FinancistoWebKitConfig.assetUrl("whatsnew.htm").toUri())
        assertNotNull(response)
        assertNull(loader.shouldInterceptRequest("https://example.com/assets/whatsnew.htm".toUri()))
    }

    @Test
    fun onReceivedErrorNotifiesOnlyForMainFrame() {
        val receivedErrors = mutableListOf<Pair<Int?, String?>>()
        val client = FinancistoWebViewClient(
            assetLoader = createTestAssetLoader(),
            onExternalUri = {},
            callbacks = WebViewCallbacks(
                onMainFrameError = { code, desc -> receivedErrors.add(code to desc) },
            ),
        )
        val webView = mock<WebView>()
        val error = mock<WebResourceErrorCompat>()
        whenever(error.errorCode).thenReturn(-2)
        whenever(error.description).thenReturn("net::ERR_NAME_NOT_RESOLVED")

        val subframeRequest = mockRequest("https://financisto.com/favicon.ico".toUri(), isForMainFrame = false)
        client.onReceivedError(webView, subframeRequest, error)
        assertTrue(receivedErrors.isEmpty())

        val mainFrameRequest = mockRequest("https://financisto.com/privacy.html".toUri(), isForMainFrame = true)
        client.onReceivedError(webView, mainFrameRequest, error)
        assertEquals(listOf(-2 to "net::ERR_NAME_NOT_RESOLVED"), receivedErrors)
    }

    @Test
    fun onReceivedErrorHandlesNullDescriptionSafely() {
        val receivedErrors = mutableListOf<Pair<Int?, String?>>()
        val client = FinancistoWebViewClient(
            assetLoader = createTestAssetLoader(),
            onExternalUri = {},
            callbacks = WebViewCallbacks(
                onMainFrameError = { code, desc -> receivedErrors.add(code to desc) },
            ),
        )
        val mainFrameRequest = mockRequest("https://financisto.com/privacy.html".toUri(), isForMainFrame = true)
        client.onReceivedError(mock(), mainFrameRequest, mock<WebResourceErrorCompat>())
        assertEquals(1, receivedErrors.size)
        assertNull(receivedErrors.first().second)
    }

    @Test
    fun onReceivedHttpErrorNotifiesOnlyForMainFrame4xxOr5xx() {
        val errors = mutableListOf<Pair<Int?, String?>>()
        val client = FinancistoWebViewClient(
            assetLoader = createTestAssetLoader(),
            onExternalUri = {},
            callbacks = WebViewCallbacks(
                onMainFrameError = { code, desc -> errors.add(code to desc) },
            ),
        )
        val webView = mock<WebView>()

        client.onReceivedHttpError(
            webView,
            mockRequest("https://financisto.com/img.png".toUri(), isForMainFrame = false),
            WebResourceResponse(
                "text/plain",
                "UTF-8",
                404,
                "Not Found",
                emptyMap(),
                ByteArrayInputStream(ByteArray(0)),
            ),
        )
        client.onReceivedHttpError(
            webView,
            mockRequest("https://financisto.com/privacy.html".toUri(), isForMainFrame = true),
            WebResourceResponse(
                "text/html",
                "UTF-8",
                200,
                "OK",
                emptyMap(),
                ByteArrayInputStream(ByteArray(0)),
            ),
        )
        assertTrue(errors.isEmpty())

        client.onReceivedHttpError(
            webView,
            mockRequest("https://financisto.com/privacy.html".toUri(), isForMainFrame = true),
            WebResourceResponse(
                "text/html",
                "UTF-8",
                500,
                "Internal Server Error",
                emptyMap(),
                ByteArrayInputStream(ByteArray(0)),
            ),
        )
        assertEquals(listOf(500 to "Internal Server Error"), errors)
    }

    @Test
    fun onRenderProcessGoneDestroysWebViewInvokesCallbackAndReturnsTrue() {
        var receivedCrash: Boolean? = null
        val client = FinancistoWebViewClient(
            assetLoader = createTestAssetLoader(),
            onExternalUri = {},
            callbacks = WebViewCallbacks(
                onRenderProcessGone = { didCrash -> receivedCrash = didCrash },
            ),
        )
        val parent = mock<ViewGroup>()
        val webView = mock<WebView>()
        whenever(webView.parent).thenReturn(parent)
        val detail = mock<RenderProcessGoneDetail>()
        whenever(detail.didCrash()).thenReturn(true)

        val handled = client.onRenderProcessGone(webView, detail)
        assertTrue(handled)
        assertEquals(true, receivedCrash)
        verify(webView).stopLoading()
        verify(parent).removeView(webView)
        verify(webView).removeAllViews()
        verify(webView).destroy()
    }

    @Test
    fun destroyWebViewSafelyIsIdempotent() {
        val webView = mock<WebView>()

        FinancistoWebKitConfig.destroyWebViewSafely(webView)
        FinancistoWebKitConfig.destroyWebViewSafely(webView)

        verify(webView, times(1)).destroy()
    }

    @Test
    fun openExternalUriAllowsOnlyHttpHttpsAndMailtoWithBrowsableCategory() {
        val app: Application = RuntimeEnvironment.getApplication()
        val allowedUris = listOf(
            "https://github.com/oenukr/financisto".toUri(),
            "http://billybarker.net/".toUri(),
            "mailto:support@financisto.com".toUri(),
        )
        allowedUris.forEach { uri ->
            assertTrue("Expected $uri to be allowed", FinancistoWebKitConfig.openExternalUri(app, uri))
            val started = shadowOf(app).nextStartedActivity
            assertNotNull("Expected activity to start for $uri", started)
            assertEquals(Intent.ACTION_VIEW, started.action)
            assertEquals(uri, started.data)
            assertTrue(started.hasCategory(Intent.CATEGORY_BROWSABLE))
            assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        }
    }

    @Test
    fun openExternalUriBlocksDisallowedSchemes() {
        val app: Application = RuntimeEnvironment.getApplication()
        val blockedUris = listOf(
            "file:///etc/hosts".toUri(),
            "content://ru.orangesoftware.financisto/secret".toUri(),
            "javascript:alert(1)".toUri(),
            "tel:+15551234567".toUri(),
            "intent://scan/#Intent;scheme=zxing;end".toUri(),
        )
        blockedUris.forEach { uri ->
            assertFalse("Expected $uri to be blocked", FinancistoWebKitConfig.openExternalUri(app, uri))
            assertNull("Did not expect activity to start for $uri", shadowOf(app).nextStartedActivity)
        }
    }

    @Test
    fun assetLoaderSafelyIgnoresOpaqueAndMalformedUris() {
        val loader = createTestAssetLoader()
        val uris = listOf(
            "about:blank".toUri(),
            "data:text/html,hello".toUri(),
            "blob:null/123".toUri(),
        )
        uris.forEach { uri ->
            assertNull("Expected null response for $uri", loader.shouldInterceptRequest(uri))
        }
    }

    private fun createTestAssetLoader(): WebViewAssetLoader =
        FinancistoWebKitConfig.createAssetLoader(RuntimeEnvironment.getApplication())

    private fun mockRequest(
        uri: Uri,
        isForMainFrame: Boolean = true,
    ): WebResourceRequest {
        val request = mock<WebResourceRequest>()
        whenever(request.url).thenReturn(uri)
        whenever(request.isForMainFrame).thenReturn(isForMainFrame)
        return request
    }
}
