// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.activity

import android.annotation.SuppressLint
import androidx.appstate.transform.testing.transformTest
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.orangesoftware.financisto.R
import ru.orangesoftware.financisto.ui.web.WebPageErrorReason
import ru.orangesoftware.financisto.ui.web.WebPageLoadState

@RunWith(RobolectricTestRunner::class)
class AboutViewModelTest {

    @Test
    fun defaultStateUsesWhatsNewTabAndAppVersion() = transformTest {
        val viewModel = createViewModel(testDispatcher, backgroundScope)
        advance()

        val state = viewModel.uiState.value
        assertEquals("v. 1.8.3", state.appVersion)
        assertEquals(AboutTab.WHATS_NEW, state.selectedTab)
        assertEquals(AboutTab.entries, state.tabs)
        assertEquals(
            "https://appassets.androidplatform.net/assets/whatsnew.htm",
            state.selectedTab.url,
        )
        assertEquals(WebPageLoadState.Loading, state.loadState)
        assertEquals(0, state.reloadNonce)
        assertEquals(0, state.rendererGeneration)
    }

    @Test
    fun selectTabUpdatesSelectedTabAndUrl() = transformTest {
        val viewModel = createViewModel(testDispatcher, backgroundScope)
        advance()

        viewModel.selectTab(AboutTab.PRIVACY_POLICY)
        advance()
        assertEquals(AboutTab.PRIVACY_POLICY, viewModel.uiState.value.selectedTab)
        assertEquals("https://financisto.com/privacy.html", viewModel.uiState.value.selectedTab.url)

        viewModel.selectTab(AboutTab.LICENSE)
        advance()
        assertEquals(AboutTab.LICENSE, viewModel.uiState.value.selectedTab)
        assertEquals(
            "https://appassets.androidplatform.net/assets/gpl-2.0-standalone.htm",
            viewModel.uiState.value.selectedTab.url,
        )

        viewModel.selectTab(AboutTab.ABOUT)
        advance()
        assertEquals(AboutTab.ABOUT, viewModel.uiState.value.selectedTab)
        assertEquals(
            "https://appassets.androidplatform.net/assets/about.htm",
            viewModel.uiState.value.selectedTab.url,
        )
    }

    @Test
    fun tabMetadataMatchesExpectedUrlsAndStringResources() {
        assertEquals(R.string.whats_new, AboutTab.WHATS_NEW.titleRes)
        assertEquals("https://appassets.androidplatform.net/assets/whatsnew.htm", AboutTab.WHATS_NEW.url)

        assertEquals(R.string.privacy_policy, AboutTab.PRIVACY_POLICY.titleRes)
        assertEquals("https://financisto.com/privacy.html", AboutTab.PRIVACY_POLICY.url)

        assertEquals(R.string.license, AboutTab.LICENSE.titleRes)
        assertEquals(
            "https://appassets.androidplatform.net/assets/gpl-2.0-standalone.htm",
            AboutTab.LICENSE.url,
        )

        assertEquals(R.string.about, AboutTab.ABOUT.titleRes)
        assertEquals("https://appassets.androidplatform.net/assets/about.htm", AboutTab.ABOUT.url)
    }

    @SuppressLint("RestrictedApi")
    @Test
    fun savedStateHandleRestoresSelectedTabViaSavedStateContainer() = transformTest {
        val originalHandle = SavedStateHandle()
        val viewModel1 = createViewModel(testDispatcher, backgroundScope, originalHandle)
        advance()

        viewModel1.selectTab(AboutTab.LICENSE)
        advance()
        advanceUntilIdle()
        advance()
        assertEquals(AboutTab.LICENSE, viewModel1.uiState.value.selectedTab)

        val savedBundle = originalHandle.savedStateProvider().saveState()
        val restoredHandle = SavedStateHandle.createHandle(savedBundle, null)

        val viewModel2 = createViewModel(testDispatcher, backgroundScope, restoredHandle)
        advance()

        assertEquals(AboutTab.LICENSE, viewModel2.uiState.value.selectedTab)
    }

    @Test
    fun pageLoadLifecycleTransitionsFromLoadingToLoaded() = transformTest {
        val viewModel = createViewModel(testDispatcher, backgroundScope)
        advance()

        viewModel.onPageLoadStarted()
        advance()
        assertEquals(WebPageLoadState.Loading, viewModel.uiState.value.loadState)

        viewModel.onPageLoadFinished()
        advance()
        assertEquals(WebPageLoadState.Loaded, viewModel.uiState.value.loadState)
    }

    @Test
    fun pageLoadFinishedAfterErrorPreservesErrorState() = transformTest {
        val viewModel = createViewModel(testDispatcher, backgroundScope)
        advance()

        viewModel.onPageLoadStarted()
        advance()
        viewModel.onPageLoadError("ERR_NAME_NOT_RESOLVED")
        advance()
        viewModel.onPageLoadFinished()
        advance()

        assertEquals(
            WebPageLoadState.Error(
                reason = WebPageErrorReason.LOAD_FAILED,
                detail = "ERR_NAME_NOT_RESOLVED",
            ),
            viewModel.uiState.value.loadState,
        )
    }

    @Test
    fun retryIncrementsReloadNonceAndResetsToLoading() = transformTest {
        val viewModel = createViewModel(testDispatcher, backgroundScope)
        advance()

        viewModel.onPageLoadError("ERR_TIMED_OUT")
        advance()
        viewModel.retry()
        advance()

        val state = viewModel.uiState.value
        assertEquals(WebPageLoadState.Loading, state.loadState)
        assertEquals(1, state.reloadNonce)
        assertEquals(0, state.rendererGeneration)
    }

    @Test
    fun renderProcessGoneAndRetryIncrementsRendererGeneration() = transformTest {
        val viewModel = createViewModel(testDispatcher, backgroundScope)
        advance()

        viewModel.onRenderProcessGone()
        advance()
        assertEquals(
            WebPageLoadState.Error(reason = WebPageErrorReason.RENDERER_CRASHED),
            viewModel.uiState.value.loadState,
        )

        viewModel.retry()
        advance()

        val state = viewModel.uiState.value
        assertEquals(WebPageLoadState.Loading, state.loadState)
        assertEquals(1, state.reloadNonce)
        assertEquals(1, state.rendererGeneration)
    }

    @Test
    fun selectTabResetsErrorStateToLoading() = transformTest {
        val viewModel = createViewModel(testDispatcher, backgroundScope)
        advance()

        viewModel.onPageLoadError("ERR_FAILED")
        advance()
        assertEquals(
            WebPageLoadState.Error(
                reason = WebPageErrorReason.LOAD_FAILED,
                detail = "ERR_FAILED",
            ),
            viewModel.uiState.value.loadState,
        )

        viewModel.selectTab(AboutTab.ABOUT)
        advance()

        assertEquals(AboutTab.ABOUT, viewModel.uiState.value.selectedTab)
        assertEquals(WebPageLoadState.Loading, viewModel.uiState.value.loadState)
        assertEquals(0, viewModel.uiState.value.rendererGeneration)
    }

    @Test
    fun selectTabAfterRenderProcessGoneIncrementsRendererGeneration() = transformTest {
        val viewModel = createViewModel(testDispatcher, backgroundScope)
        advance()

        viewModel.onRenderProcessGone()
        advance()
        assertEquals(
            WebPageLoadState.Error(reason = WebPageErrorReason.RENDERER_CRASHED),
            viewModel.uiState.value.loadState,
        )

        viewModel.selectTab(AboutTab.ABOUT)
        advance()

        val state = viewModel.uiState.value
        assertEquals(AboutTab.ABOUT, state.selectedTab)
        assertEquals(WebPageLoadState.Loading, state.loadState)
        assertEquals(1, state.rendererGeneration)
    }

    @Test
    fun nonCrashErrorAfterRenderProcessGoneStillIncrementsRendererGenerationOnRetry() = transformTest {
        val viewModel = createViewModel(testDispatcher, backgroundScope)
        advance()

        viewModel.onRenderProcessGone()
        advance()
        viewModel.onPageLoadError("ERR_FAILED")
        advance()
        viewModel.retry()
        advance()

        val state = viewModel.uiState.value
        assertEquals(WebPageLoadState.Loading, state.loadState)
        assertEquals(1, state.reloadNonce)
        assertEquals(1, state.rendererGeneration)
    }

    @Test
    fun nonCrashErrorAfterRenderProcessGoneStillIncrementsRendererGenerationOnSelectTab() = transformTest {
        val viewModel = createViewModel(testDispatcher, backgroundScope)
        advance()

        viewModel.onRenderProcessGone()
        advance()
        viewModel.onPageLoadError("ERR_FAILED")
        advance()
        viewModel.selectTab(AboutTab.LICENSE)
        advance()

        val state = viewModel.uiState.value
        assertEquals(AboutTab.LICENSE, state.selectedTab)
        assertEquals(WebPageLoadState.Loading, state.loadState)
        assertEquals(1, state.rendererGeneration)
    }

    private fun createViewModel(
        dispatcher: CoroutineDispatcher,
        scope: CoroutineScope,
        savedStateHandle: SavedStateHandle = SavedStateHandle(),
    ): AboutViewModel {
        return AboutViewModel(
            savedStateHandle = savedStateHandle,
            appVersion = "v. 1.8.3",
            transformDispatcher = dispatcher,
            stateScope = scope,
        )
    }
}
