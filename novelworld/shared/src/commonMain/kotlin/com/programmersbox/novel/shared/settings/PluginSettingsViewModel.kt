package com.programmersbox.novel.shared.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.lnreader.LnPluginSetting
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach

/** @param loading whether the sources are not known yet, like in a tab that is restored when the app starts */
data class PluginSettingsState(
    val title: String,
    val settings: List<LnPluginSetting>,
    val loading: Boolean,
)

class PluginSettingsViewModel(
    private val serviceName: String,
    private val sourceRepository: SourceRepository,
    private val store: PluginSettingsStore,
) : ViewModel() {
    var state by mutableStateOf(read(oldTitle = ""))
        private set

    init {
        // The plugin can be updated or uninstalled at any time.
        merge(sourceRepository.sources, sourceRepository.hasLoaded, store.unsaved)
            .onEach { refresh() }
            .launchIn(viewModelScope)
    }

    fun change(setting: LnPluginSetting) {
        store.change(serviceName, setting)
        refresh()
    }

    private fun refresh() {
        state = read(state.title)
    }

    private fun read(oldTitle: String): PluginSettingsState {
        val settings = store.settings(serviceName).orEmpty()
        val loading = settings.isEmpty() && !sourceRepository.hasLoaded.value
        val name = sourceRepository.toSourceByApiServiceName(serviceName)?.apiService?.displayName
        return PluginSettingsState(
            title = name ?: oldTitle.ifEmpty { if (loading) "" else serviceName },
            settings = settings,
            loading = loading,
        )
    }
}
