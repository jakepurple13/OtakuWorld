package com.programmersbox.kmpuiviews.presentation.settings.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.kmpuiviews.domain.aimodel.AiModelId
import com.programmersbox.kmpuiviews.domain.aimodel.ModelCatalog
import com.programmersbox.kmpuiviews.domain.aimodel.ModelPickerActions
import com.programmersbox.kmpuiviews.domain.aimodel.ModelTile
import com.programmersbox.kmpuiviews.domain.aimodel.ModelTiles
import com.programmersbox.kmpuiviews.domain.aimodel.RunMode
import com.programmersbox.kmpuiviews.domain.aimodel.TileState
import com.programmersbox.kmpuiviews.domain.aimodel.UnusedModels
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiSettings
import com.programmersbox.kmpuiviews.domain.aitext.AiTask
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.domain.aitext.AiToggle
import com.programmersbox.kmpuiviews.domain.aitext.OllamaModels
import com.programmersbox.kmpuiviews.domain.aitext.OllamaModelsState
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AiSettingsUi(
    val enabled: Boolean,
    val disabled: Set<AiToggle>,
    /** Null where there is no model to pick (desktop, iOS). */
    val picker: ModelPickerUi? = null,
    /** Size of the model files nothing runs. */
    val unusedBytes: Long = 0,
) {
    /** The feature switches wait for a model that can answer. */
    val featuresReady: Boolean get() = picker == null || picker.tiles.any { it.inUse }

    /** False for a switch that does nothing with the model in use. Not while Nano may turn out to be that model. */
    fun isAvailable(toggle: AiToggle): Boolean = !toggle.needsFacts || picker == null || picker.asking ||
            picker.tiles.none { it.inUse && !ModelCatalog.factsChecked(it.id) }

    /** Not while Nano may turn out to be ready, or when there is nothing here the user could set up. */
    val showsSetUpNote: Boolean
        get() = !featuresReady && picker?.asking == false &&
                picker.tiles.any { it.state != TileState.Unsupported && it.state !is TileState.SettingUp }
}

/** What the Integrations row says about AI. */
sealed interface AiSummary {
    data object Off : AiSummary
    data object NeedsModel : AiSummary

    /** Out of the features the model in use can do. */
    data class Features(val on: Int, val total: Int) : AiSummary
}

/** Null while it isn't known which model answers. */
fun AiSettingsUi.summary(ollama: OllamaModelsState?): AiSummary? = when {
    !enabled -> AiSummary.Off
    ollama == OllamaModelsState.Loading || picker?.asking == true -> null
    ollama is OllamaModelsState.NotRunning -> AiSummary.NeedsModel
    ollama is OllamaModelsState.Running && ollama.selected == null -> AiSummary.NeedsModel
    !featuresReady -> AiSummary.NeedsModel
    else -> AiToggle.entries.filter(::isAvailable).let { AiSummary.Features(on = (it - disabled).size, total = it.size) }
}

/** A made-up description for "Try it", so a test run never reads the user's library. */
internal const val SAMPLE_DESCRIPTION =
    "Maomao, a young woman trained in medicine by her apothecary father, is kidnapped and sold as a servant " +
            "to the emperor's palace. She keeps her skills hidden until the emperor's infant children fall ill. " +
            "When she secretly warns the concubines that their makeup is poisoning them, the eunuch Jinshi notices, " +
            "promotes her to food taster, and starts bringing her every strange case in the rear palace. Each " +
            "mystery pulls her deeper into court intrigue she would rather avoid."

class AiSettingsViewModel(
    private val settings: AiSettings,
    private val aiText: AiText,
    private val picker: ModelPickerActions? = null,
    private val unused: UnusedModels? = null,
    private val ollama: OllamaModels? = null,
) : ViewModel() {
    /** Null where AI doesn't run through Ollama (everywhere but desktop). */
    val ollamaState: StateFlow<OllamaModelsState?> = ollama?.state ?: MutableStateFlow(null)

    private val selected = MutableStateFlow<AiModelId?>(null)

    private val sampleTask = AiTask(aiText, viewModelScope)
    val sample: StateFlow<AiTextState> = sampleTask.state

    /** The last known model in use, by name and size, because the user's own file can be replaced. */
    private var sampled: Triple<AiModelId, String, Long?>? = null

    // Everything stops while the page or the app is in the background and keeps its last value. So Android is asked
    // about Nano once each time the page shows.
    private val tiles: StateFlow<ModelTiles?> = (picker?.tiles ?: flowOf(ModelTiles(emptyList())))
        // Fixed once Nano is known: the panel must not jump when another model takes over
        .onEach { if (!it.asking) selected.compareAndSet(null, openingTile(it.list)) }
        .onEach(::dropOldSample)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    /** The downloads and copies that are running. Apart from [ui], because it changes all the time. */
    val progress: StateFlow<Map<AiModelId, TileState.Downloading>> = tiles
        .map { tiles -> tiles?.list.orEmpty().mapNotNull { tile -> (tile.state as? TileState.Downloading)?.let { tile.id to it } }.toMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), emptyMap())

    private val unusedBytes: StateFlow<Long> = (unused?.bytes ?: flowOf(0L))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), 0)

    /** Null until settings and tiles have loaded. */
    val ui: StateFlow<AiSettingsUi?> = combine(
        settings.enabled,
        settings.disabled,
        tiles.map { it?.copy(list = it.list.map(ModelTile::withoutProgress)) }.distinctUntilChanged(),
        selected,
        unusedBytes,
    ) { enabled, disabled, tiles, selected, unusedBytes ->
        tiles ?: return@combine null
        AiSettingsUi(
            enabled = enabled,
            disabled = disabled,
            // The selected tile can go, when Android no longer offers Nano
            picker = (tiles.list.firstOrNull { it.id == selected }?.id ?: openingTile(tiles.list))
                ?.let { ModelPickerUi(tiles.list, it, tiles.asking) },
            unusedBytes = unusedBytes,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    private var refreshing: Job? = null

    private val _askMetered = MutableStateFlow<AiModelId?>(null)

    /** The model to confirm a download for, because the connection may cost money. */
    val askMetered: StateFlow<AiModelId?> = _askMetered.asStateFlow()

    init {
        refresh()
    }

    fun selectTile(id: AiModelId) {
        selected.value = id
    }

    /** Everything but the file picker and the docs, which the page opens itself. */
    fun onPanelAction(action: PanelAction, id: AiModelId) {
        val picker = picker ?: return
        selected.compareAndSet(null, id)
        when (action) {
            PanelAction.Download, PanelAction.TryAgain -> download(id)
            PanelAction.GetLight -> {
                selectTile(AiModelId.Qwen3Light)
                download(AiModelId.Qwen3Light)
            }

            PanelAction.RetryNow -> picker.retry(id)
            PanelAction.UseMobileData -> picker.download(id, allowMetered = true)
            PanelAction.Cancel -> picker.cancel(id)
            PanelAction.TestSlowerMode, PanelAction.TryAgainAnyway -> check(id, RunMode.Slow)
            PanelAction.TryFastMode -> check(id, RunMode.Fast)
            PanelAction.CheckModel -> check(id, if (ModelCatalog.spec(id)?.fastFirst == true) RunMode.Fast else RunMode.Slow)
            PanelAction.TryIt -> trySample()
            PanelAction.Use -> changeModel { picker.use(id) }
            PanelAction.Remove -> changeModel { picker.remove(id) }
            PanelAction.Dismiss -> picker.dismissError(id)
            PanelAction.ChooseFile, PanelAction.ChooseAnotherFile, PanelAction.Replace, PanelAction.WhichModel -> Unit
        }
    }

    private fun download(id: AiModelId) {
        val picker = picker ?: return
        if (picker.isMetered()) _askMetered.value = id else picker.download(id, allowMetered = false)
    }

    /** Without [allow] the download waits for Wi-Fi. */
    fun answerMetered(allow: Boolean) {
        _askMetered.value?.let { picker?.download(it, allowMetered = allow) }
        dismissMetered()
    }

    fun dismissMetered() {
        _askMetered.value = null
    }

    fun importModel(file: PlatformFile) {
        selected.compareAndSet(null, AiModelId.Own)
        picker?.import(file)
    }

    fun removeUnused() = save { unused?.removeAll() }

    /** An answer says nothing about the model that took over. */
    private fun dropOldSample(tiles: ModelTiles) {
        if (tiles.asking) return
        val inUse = tiles.list.firstOrNull { it.inUse }?.let { Triple(it.id, it.name, it.sizeBytes) } ?: return
        if (sampled != null && sampled != inUse) sampleTask.reset()
        sampled = inUse
    }

    private fun check(id: AiModelId, mode: RunMode) = changeModel { picker?.check(id, mode) }

    /** A running sample would hold the change up, and its text is from the model before. */
    private fun changeModel(block: suspend () -> Unit) {
        sampleTask.reset()
        save(block)
    }

    fun selectOllamaModel(name: String) {
        viewModelScope.launch {
            ollama?.select(name)
            refresh()
        }
    }

    /** Asks Ollama for its models again. It can be slow, so nothing waits for it. */
    fun refresh() {
        refreshing?.cancel()
        refreshing = viewModelScope.launch {
            try {
                ollama?.refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The panel keeps its last state
            }
        }
    }

    fun setEnabled(v: Boolean) = save { settings.setEnabled(v) }
    fun setFeature(t: AiToggle, on: Boolean) = save { settings.setFeatureEnabled(t, on) }

    /** Streams a TL;DR of a fixed sample with the current engine. Ignores feature switches, not the master switch. */
    fun trySample() {
        viewModelScope.launch {
            if (!sampleTask.start(AiFeature.TrySample, SAMPLE_DESCRIPTION)) {
                sampleTask.fail("No on-device AI engine is ready")
            }
        }
    }

    private fun save(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
