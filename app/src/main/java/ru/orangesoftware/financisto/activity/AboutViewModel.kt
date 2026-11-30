// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.activity

import android.os.Bundle
import androidx.annotation.StringRes
import androidx.appstate.transform.transform
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.savedstate.SavedStateContainer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ru.orangesoftware.financisto.R
import ru.orangesoftware.financisto.ui.web.FinancistoWebKitConfig
import ru.orangesoftware.financisto.ui.web.WebPageErrorReason
import ru.orangesoftware.financisto.ui.web.WebPageLoadState

enum class AboutTab(
    @param:StringRes val titleRes: Int,
    val url: String,
) {
    WHATS_NEW(R.string.whats_new, FinancistoWebKitConfig.assetUrl("whatsnew.htm")),
    PRIVACY_POLICY(R.string.privacy_policy, "https://financisto.com/privacy.html"),
    LICENSE(R.string.license, FinancistoWebKitConfig.assetUrl("gpl-2.0-standalone.htm")),
    ABOUT(R.string.about, FinancistoWebKitConfig.assetUrl("about.htm")),
}

data class AboutUiState(
    val appVersion: String,
    val selectedTab: AboutTab = AboutTab.WHATS_NEW,
    val tabs: List<AboutTab> = AboutTab.entries,
    val loadState: WebPageLoadState = WebPageLoadState.Loading,
    val reloadNonce: Int = 0,
    val rendererGeneration: Int = 0,
)

@Suppress("InjectDispatcher")
class AboutViewModel(
    savedStateHandle: SavedStateHandle,
    private val appVersion: String,
    transformDispatcher: CoroutineDispatcher = Dispatchers.Default,
    stateScope: CoroutineScope? = null,
) : ViewModel() {

    private val scope: CoroutineScope = stateScope ?: viewModelScope
    private val selectedTabOverride = mutableStateOf<AboutTab?>(null)
    private val loadStateAtom = mutableStateOf<WebPageLoadState>(WebPageLoadState.Loading)
    private val reloadNonceAtom = mutableIntStateOf(0)
    private val rendererGenerationAtom = mutableIntStateOf(0)
    private val rendererValidAtom = mutableStateOf(true)

    private val container = SavedStateContainer().apply {
        savedStateHandle.get<Bundle>(KEY_TRANSFORM_CONTAINER)?.let(::restoreState)
        savedStateHandle.setSavedStateProvider(KEY_TRANSFORM_CONTAINER) { saveState() }
    }

    val uiState: State<AboutUiState> = transform(
        initialValue = AboutUiState(appVersion = appVersion),
        scope = scope,
        container = container,
        dispatcher = transformDispatcher,
    ) {
        var savedTabOrdinal by rememberSaveable { mutableIntStateOf(AboutTab.WHATS_NEW.ordinal) }
        val resolvedTab = selectedTabOverride.value
            ?: AboutTab.entries.getOrElse(savedTabOrdinal) { AboutTab.WHATS_NEW }
        SideEffect {
            if (savedTabOrdinal != resolvedTab.ordinal) {
                Snapshot.withMutableSnapshot {
                    savedTabOrdinal = resolvedTab.ordinal
                }
            }
        }
        AboutUiState(
            appVersion = appVersion,
            selectedTab = resolvedTab,
            tabs = AboutTab.entries,
            loadState = loadStateAtom.value,
            reloadNonce = reloadNonceAtom.intValue,
            rendererGeneration = rendererGenerationAtom.intValue,
        )
    }

    fun selectTab(tab: AboutTab) {
        Snapshot.withMutableSnapshot {
            selectedTabOverride.value = tab
            ensureValidRendererForNavigation()
            loadStateAtom.value = WebPageLoadState.Loading
        }
    }

    fun onPageLoadStarted() {
        Snapshot.withMutableSnapshot {
            loadStateAtom.value = WebPageLoadState.Loading
        }
    }

    fun onPageLoadFinished() {
        Snapshot.withMutableSnapshot {
            if (loadStateAtom.value !is WebPageLoadState.Error) {
                loadStateAtom.value = WebPageLoadState.Loaded
            }
        }
    }

    fun onPageLoadError(detail: String?) {
        Snapshot.withMutableSnapshot {
            loadStateAtom.value = WebPageLoadState.Error(
                reason = WebPageErrorReason.LOAD_FAILED,
                detail = detail,
            )
        }
    }

    fun onRenderProcessGone() {
        Snapshot.withMutableSnapshot {
            rendererValidAtom.value = false
            loadStateAtom.value = WebPageLoadState.Error(
                reason = WebPageErrorReason.RENDERER_CRASHED,
            )
        }
    }

    fun retry() {
        Snapshot.withMutableSnapshot {
            ensureValidRendererForNavigation()
            loadStateAtom.value = WebPageLoadState.Loading
            reloadNonceAtom.intValue += 1
        }
    }

    private fun ensureValidRendererForNavigation() {
        if (!rendererValidAtom.value) {
            rendererGenerationAtom.intValue += 1
            rendererValidAtom.value = true
        }
    }

    companion object {
        internal const val KEY_TRANSFORM_CONTAINER = "about_transform_container"
    }
}
