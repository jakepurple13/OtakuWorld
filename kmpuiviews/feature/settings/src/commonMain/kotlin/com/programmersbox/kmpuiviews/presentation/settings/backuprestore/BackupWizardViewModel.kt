package com.programmersbox.kmpuiviews.presentation.settings.backuprestore

import com.programmersbox.kmpuiviews.utils.isLocked
import androidx.lifecycle.ViewModel
import com.programmersbox.telemetry.events.BackupCreated
import com.programmersbox.telemetry.NoOpAnalytics
import com.programmersbox.telemetry.Analytics
import androidx.lifecycle.viewModelScope
import com.programmersbox.favoritesdatabase.ListDao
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

data class BackupWizardUiState(
    val step: BackupWizardStep = BackupWizardStep.SelectItems,
    val items: List<WizardItemState> = emptyList(),
    val results: List<ItemResult> = emptyList(),
)

private const val LISTS_KEY = "lists.json"

class BackupWizardViewModel<F>(
    uiInfos: List<BackupUiInfo>,
    private val listDao: ListDao? = null,
    private val resultsFlow: Flow<List<ItemResult>> = emptyFlow(),
    private val startBackup: (F, Set<String>, Set<String>?) -> Unit,
    private val analytics: Analytics = NoOpAnalytics,
) : ViewModel() {

    private val _state = MutableStateFlow(
        BackupWizardUiState(items = uiInfos.map { WizardItemState(uiInfo = it) })
    )
    val state: StateFlow<BackupWizardUiState> = _state.asStateFlow()

    private var resultsJob: Job? = null

    init {
        viewModelScope.launch {
            uiInfos.forEach { loadSummaryIfNeeded(it.key) }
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
        loadSummaryIfNeeded(key)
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
            s.copy(step = BackupWizardStep.Review)
        }
        _state.value.items.forEach { if (it.selected && it.summary == null) loadSummaryIfNeeded(it.uiInfo.key) }
    }

    fun goToSelectItems() {
        _state.update { s ->
            s.copy(step = BackupWizardStep.SelectItems)
        }
    }

    fun confirm(file: F) {
        val keys = _state.value
            .items
            .filter { it.selected }
            .map { it.uiInfo.key }
            .toSet()
        val selectedListIds = _state.value
            .items
            .find { it.uiInfo.key == LISTS_KEY }
            ?.subItems
            ?.takeIf { it.isNotEmpty() }
            ?.let { all -> all.filter { it.selected }.map { it.id }.toSet().takeIf { it.size != all.size } }
        _state.update { it.copy(step = BackupWizardStep.Executing, results = emptyList()) }
        resultsJob?.cancel()
        resultsJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            // The results flow replays the last finished run until the new one shows up,
            // so read it before starting and skip that stale value.
            val stale = resultsFlow.firstOrNull()?.takeIf { it.isNotEmpty() }
            startBackup(file, keys, selectedListIds)
            resultsFlow.dropWhile { it == stale }.collect { results ->
                _state.update { it.copy(results = results) }
                if (results.map { r -> r.key }.toSet() == keys) {
                    _state.update { it.copy(step = BackupWizardStep.Complete) }
                    analytics.log(BackupCreated(BackupCreated.FILE, success = results.all { r -> r.success }))
                }
            }
        }
    }

    private fun loadSummaryIfNeeded(key: String) {
        val current = _state.value.items.find { it.uiInfo.key == key } ?: return
        if (current.summary != null) return
        viewModelScope.launch {
            val summary = current.uiInfo.currentSummary()
            val subItems = if (key == LISTS_KEY && listDao != null) {
                listDao.getAllListsSync().map {
                    ListSubItemState(
                        id = it.item.uuid,
                        name = it.item.name,
                        coverUrl = it.list.firstOrNull()?.imageUrl,
                        itemCount = it.list.size,
                        requiresBiometric = it.item.isLocked(),
                    )
                }
            } else {
                null
            }
            _state.update { s ->
                s.copy(items = s.items.map {
                    if (it.uiInfo.key == key) it.copy(summary = summary, subItems = subItems) else it
                })
            }
        }
    }
}
