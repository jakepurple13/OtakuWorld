package com.programmersbox.kmpuiviews.presentation.settings.backuprestore

import com.programmersbox.kmpuiviews.utils.isLocked
import androidx.lifecycle.ViewModel
import com.programmersbox.telemetry.events.RestoreFinished
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.Analytics
import androidx.lifecycle.viewModelScope
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.sharedcomponents.backup.BackupDataSummary
import com.programmersbox.sharedcomponents.backup.BackupUiInfo
import com.programmersbox.sharedcomponents.backup.ItemResult
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RestoreWizardUiState<F>(
    val step: RestoreWizardStep = RestoreWizardStep.PickFile,
    val file: F? = null,
    val items: List<WizardItemState> = emptyList(),
    val results: List<ItemResult> = emptyList(),
    val error: String? = null,
)

private const val LISTS_KEY = "lists.json"

class RestoreWizardViewModel<F>(
    private val uiInfos: List<BackupUiInfo>,
    private val peekZip: suspend (F) -> Map<String, BackupDataSummary>,
    private val peekListContents: suspend (F) -> List<CustomList> = { emptyList() },
    private val resultsFlow: Flow<List<ItemResult>> = emptyFlow(),
    private val startRestore: (F, Set<String>, Set<String>?) -> Unit,
    private val analytics: Analytics = NoOpAnalytics,
) : ViewModel() {

    private val _state = MutableStateFlow(RestoreWizardUiState<F>())
    val state: StateFlow<RestoreWizardUiState<F>> = _state.asStateFlow()

    private var resultsJob: Job? = null

    fun pickFile(file: F) {
        viewModelScope.launch {
            val summaries = runCatching { peekZip(file) }
                .onFailure { e -> _state.update { it.copy(error = e.message ?: "Could not read backup file") } }
                .getOrNull() ?: return@launch
            val items = uiInfos
                .filter { summaries.containsKey(it.key) }
                .map { WizardItemState(uiInfo = it, summary = summaries[it.key]) }
            _state.update { it.copy(file = file, step = RestoreWizardStep.SelectItems, items = items, error = null) }

            if (items.any { it.uiInfo.key == LISTS_KEY }) {
                val subItems = runCatching { peekListContents(file) }.getOrDefault(emptyList()).map {
                    ListSubItemState(
                        id = it.item.uuid,
                        name = it.item.name,
                        coverUrl = it.list.firstOrNull()?.imageUrl,
                        itemCount = it.list.size,
                        requiresBiometric = it.item.isLocked(),
                    )
                }
                _state.update { s ->
                    s.copy(items = s.items.map { item -> if (item.uiInfo.key == LISTS_KEY) item.copy(subItems = subItems) else item })
                }
            }
        }
    }

    fun toggleSelected(key: String) {
        _state.update { s ->
            s.copy(items = s.items.map { if (it.uiInfo.key == key) it.copy(selected = !it.selected) else it })
        }
    }

    fun toggleExpanded(key: String) {
        _state.update { s ->
            s.copy(items = s.items.map { if (it.uiInfo.key == key) it.copy(expanded = !it.expanded) else it })
        }
    }

    fun toggleListSelected(listId: String) {
        _state.update { s ->
            s.copy(items = s.items.map { item ->
                if (item.uiInfo.key != LISTS_KEY) item
                else item.copy(subItems = item.subItems?.map { if (it.id == listId) it.copy(selected = !it.selected) else it })
            })
        }
    }

    fun selectAll() {
        _state.update { s -> s.copy(items = s.items.map { it.copy(selected = true) }) }
    }

    fun deselectAll() {
        _state.update { s -> s.copy(items = s.items.map { it.copy(selected = false) }) }
    }

    fun goToReview() {
        _state.update { s ->
            s.copy(step = RestoreWizardStep.Review)
        }
    }

    fun goToSelectItems() {
        _state.update { s ->
            s.copy(step = RestoreWizardStep.SelectItems)
        }
    }

    fun goToChooseFile() {
        _state.update { s ->
            s.copy(step = RestoreWizardStep.PickFile)
        }
    }

    fun confirm() {
        val file = _state.value.file ?: return
        val keys = _state.value.items
            .filter { it.selected }
            .map { it.uiInfo.key }
            .toSet()
        val selectedListIds = _state.value.items
            .find { it.uiInfo.key == LISTS_KEY }
            ?.subItems
            ?.takeIf { it.isNotEmpty() }
            ?.let { all -> all.filter { it.selected }.map { it.id }.toSet().takeIf { it.size != all.size } }
        _state.update { it.copy(step = RestoreWizardStep.Executing, results = emptyList()) }
        resultsJob?.cancel()
        resultsJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            // The results flow replays the last finished run until the new one shows up,
            // so read it before starting and skip that stale value.
            val stale = resultsFlow.firstOrNull()?.takeIf { it.isNotEmpty() }
            startRestore(file, keys, selectedListIds)
            resultsFlow.dropWhile { it == stale }.collect { results ->
                _state.update { it.copy(results = results) }
                if (results.map { r -> r.key }.toSet() == keys) {
                    _state.update { it.copy(step = RestoreWizardStep.Complete) }
                    analytics.log(RestoreFinished(success = results.all { r -> r.success }, categories = results.size))
                }
            }
        }
    }
}
