package com.programmersbox.kmpuiviews.presentation.settings.translationhub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.datastore.ChapterLanguageMode
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.domain.TranslationLanguage
import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TranslationHubState(
    val mode: ChapterLanguageMode,
    val target: TranslationLanguage,
)

private val EnglishFallback = TranslationLanguage("en", "English", "English", "En")

class TranslationHubViewModel(
    private val settings: NewSettingsHandling,
) : ViewModel() {

    val state: StateFlow<TranslationHubState> = combine(
        settings.chapterLanguageMode.asFlow(),
        settings.translationTargetLanguage.asFlow(),
    ) { mode, targetCode ->
        TranslationHubState(
            mode = mode,
            target = TranslationLanguages.byCode(targetCode)
                ?: TranslationLanguages.byCode("en")
                ?: EnglishFallback,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = TranslationHubState(
            mode = ChapterLanguageMode.HoldToPick,
            target = TranslationLanguages.byCode("en") ?: EnglishFallback,
        ),
    )

    fun setMode(mode: ChapterLanguageMode) {
        viewModelScope.launch { settings.chapterLanguageMode.set(mode) }
    }

    fun setTarget(code: String) {
        viewModelScope.launch { settings.translationTargetLanguage.set(code) }
    }
}
