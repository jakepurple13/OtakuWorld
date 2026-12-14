package com.programmersbox.kmpuiviews.presentation.settings.translationhub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.datastore.ChapterLanguageMode
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.domain.ModelState
import com.programmersbox.kmpuiviews.domain.TranslationLanguage
import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import com.programmersbox.kmpuiviews.domain.TranslationModel
import com.programmersbox.kmpuiviews.domain.TranslationModelHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TranslationHubState(
    val mode: ChapterLanguageMode,
    val target: TranslationLanguage,
    /** One row per language for the "Translate to" picker, with real model states when a model handler is usable. */
    val models: List<TranslationModel>,
    /** True when picking a language that isn't downloaded starts its download. */
    val downloadsOnPick: Boolean,
)

private val EnglishFallback = TranslationLanguage("en", "English", "English", "En")

private fun placeholder(language: TranslationLanguage) = TranslationModel(
    language = language,
    state = ModelState.NotDownloaded,
    sizeBytes = null,
    sizeIsEstimate = false,
    required = false,
    lastUsedMillis = null,
)

/** [handler] is null (or unavailable) where there are no downloadable models, e.g. desktop Ollama/Custom. */
class TranslationHubViewModel(
    private val settings: NewSettingsHandling,
    private val handler: TranslationModelHandler? = null,
) : ViewModel() {

    private val usableHandler = handler?.takeIf { it.isAvailable }

    private val placeholders = TranslationLanguages.all.map(::placeholder)

    val state: StateFlow<TranslationHubState> = combine(
        settings.chapterLanguageMode.asFlow(),
        settings.translationTargetLanguage.asFlow(),
        usableHandler?.models ?: MutableStateFlow(emptyList()),
    ) { mode, targetCode, models ->
        val byCode = models.associateBy { it.language.code }
        TranslationHubState(
            mode = mode,
            target = TranslationLanguages.byCode(targetCode)
                ?: TranslationLanguages.byCode("en")
                ?: EnglishFallback,
            models = placeholders.map { byCode[it.language.code] ?: it },
            downloadsOnPick = usableHandler != null,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = TranslationHubState(
            mode = ChapterLanguageMode.HoldToPick,
            target = TranslationLanguages.byCode("en") ?: EnglishFallback,
            models = placeholders,
            downloadsOnPick = usableHandler != null,
        ),
    )

    init {
        usableHandler?.let { h ->
            viewModelScope.launch {
                try {
                    h.refresh()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The Translation models page reports load errors; the picker just keeps the last rows.
                }
            }
        }
    }

    fun setMode(mode: ChapterLanguageMode) {
        viewModelScope.launch { settings.chapterLanguageMode.set(mode) }
    }

    fun setTarget(code: String) {
        viewModelScope.launch { settings.translationTargetLanguage.set(code) }
        val h = usableHandler ?: return
        val model = h.models.value.firstOrNull { it.language.code == code }
        if (model != null && model.state !is ModelState.Downloaded && model.state !is ModelState.Downloading) {
            h.download(code)
        }
    }
}
